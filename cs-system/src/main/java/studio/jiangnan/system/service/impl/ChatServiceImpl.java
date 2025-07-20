package studio.jiangnan.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.hash.Hashing;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import studio.jiangnan.admin.service.IKnowledgeService;
import studio.jiangnan.common.exception.ServiceException;
import studio.jiangnan.system.client.OllamaChatRequest;
import studio.jiangnan.system.client.OllamaClient;
import studio.jiangnan.system.client.PromptEngine;
import studio.jiangnan.system.domain.ChatHistory;
import studio.jiangnan.system.dto.ChatRequestDTO;
import studio.jiangnan.system.manager.SseSessionManager;
import studio.jiangnan.system.mapper.ChatHistoryMapper;
import studio.jiangnan.system.service.IChatService;
import studio.jiangnan.system.vo.ChatResponseChunkVO;

import javax.annotation.PreDestroy;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * 聊天核心业务实现 (V3 - 集成Redis缓存)
 * 编排整个问答流程，处理真正的异步流式数据推送。
 */
@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements IChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);

    // 依赖注入
    private final RedisTemplate<String, Object> redisTemplate;
    private final IKnowledgeService knowledgeService;
    private final OllamaClient ollamaClient;
    private final PromptEngine promptEngine;
    private final ChatHistoryMapper chatHistoryMapper;
    private final ObjectMapper objectMapper;
    private final SseSessionManager sseSessionManager;

    private final ExecutorService llmExecutor = Executors.newCachedThreadPool(
            r -> new Thread(r, "llm-stream-pool-" + r.hashCode()));

    // 配置项
    @Value("${llm.model}")
    private String llmModel;
    @Value("${llm.max-history-messages}")
    private int maxHistoryMessages;

    // 缓存相关常量
    private static final String QA_CACHE_PREFIX = "qa:";
    private static final long QA_CACHE_TTL = 1; // 问答缓存有效期1小时
    private static final TimeUnit QA_CACHE_TTL_UNIT = TimeUnit.HOURS;

    private static final String SESSION_HISTORY_PREFIX = "session:history:";
    private static final long SESSION_HISTORY_TTL = 30; // 会话历史有效期30分钟
    private static final TimeUnit SESSION_HISTORY_TTL_UNIT = TimeUnit.MINUTES;


    @Override
    public SseEmitter startStreamingChat(ChatRequestDTO chatRequestDTO, Long userId) {
        final SseEmitter emitter = new SseEmitter(300_000L);

        String sessionId = chatRequestDTO.getSessionId();
        if (sessionId == null || sessionId.trim().isEmpty()) {
            sessionId = UUID.randomUUID().toString();
            log.info("用户 {} 发起新会话，生成sessionId: {}", userId, sessionId);
        }

        final String finalSessionId = sessionId;
        final AtomicBoolean stopFlag = new AtomicBoolean(false);

        sseSessionManager.add(finalSessionId, emitter);

        Runnable cleanup = () -> {
            log.info("Cleaning up SSE session: {}", finalSessionId);
            stopFlag.set(true);
            sseSessionManager.remove(finalSessionId);
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError((e) -> {
            log.error("SSE session error for {}: {}", finalSessionId, e.getMessage());
            cleanup.run();
        });

        llmExecutor.execute(() -> {
            try {
                processChatStream(chatRequestDTO, userId, emitter, finalSessionId, stopFlag);
            } catch (Exception e) {
                if (!isEmitterCompleted(emitter)) {
                    log.error("Error during chat stream processing for session {}", finalSessionId, e);
                    try {
                        String errorMessage = e instanceof ServiceException ? e.getMessage() : "处理请求时发生内部错误";
                        emitter.send(SseEmitter.event().name("error").data(objectMapper.writeValueAsString(new ChatResponseChunkVO("ERROR", errorMessage, finalSessionId, null))));
                    } catch (IOException ioException) {
                        // 忽略此处异常
                    } finally {
                        emitter.completeWithError(e);
                    }
                } else {
                    log.warn("Stream for session {} was already completed, could not send error: {}", finalSessionId, e.getMessage());
                }
            }
        });

        return emitter;
    }

    private void processChatStream(ChatRequestDTO chatRequestDTO, Long userId, SseEmitter emitter, String sessionId, AtomicBoolean stopFlag) {
        final String userQuestion = chatRequestDTO.getPrompt();

        // 1. 检查问答缓存
        String questionHash = Hashing.sha256().hashString(userQuestion, StandardCharsets.UTF_8).toString();
        String cacheKey = QA_CACHE_PREFIX + questionHash;
        String cachedAnswer = (String) redisTemplate.opsForValue().get(cacheKey);

        if (cachedAnswer != null) {
            log.info("Session {}: 命中问答缓存！直接从Redis返回。", sessionId);
            try {
                ChatResponseChunkVO chunk = new ChatResponseChunkVO("CHUNK", cachedAnswer, sessionId, null);
                emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(chunk)));
                ChatResponseChunkVO doneChunk = new ChatResponseChunkVO("DONE", null, sessionId, null);
                emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(doneChunk)));
            } catch (IOException e) {
                log.error("发送缓存答案时出错: {}", e.getMessage());
            } finally {
                emitter.complete();
            }
            return; // 命中缓存，提前结束
        }

        // --- 缓存未命中，开始完整流程 ---

        ChatHistory placeholderHistory = new ChatHistory();
        placeholderHistory.setUserId(userId);
        placeholderHistory.setSessionId(sessionId);
        placeholderHistory.setPrompt(userQuestion);
        placeholderHistory.setResponse("PENDING");
        placeholderHistory.setCreateTime(LocalDateTime.now());
        placeholderHistory.setUpdateTime(LocalDateTime.now());
        chatHistoryMapper.insert(placeholderHistory);
        Long historyId = placeholderHistory.getId();

        StringBuilder fullResponse = new StringBuilder();

        // 2. 从Redis读取会话历史
        String sessionKey = SESSION_HISTORY_PREFIX + sessionId;
        try {
            List<Object> historyObjects = redisTemplate.opsForList().range(sessionKey, 0, maxHistoryMessages - 1);
            List<ChatHistory> histories;

            if (!CollectionUtils.isEmpty(historyObjects)) {
                log.info("Session {}: 从Redis加载了 {} 条对话历史。", sessionId, historyObjects.size());
                histories = historyObjects.stream()
                        .map(obj -> objectMapper.convertValue(obj, ChatHistory.class))
                        .collect(Collectors.toList());
            } else {
                log.info("Session {}: Redis中无对话历史，从数据库查询。", sessionId);
                histories = chatHistoryMapper.selectList(new LambdaQueryWrapper<ChatHistory>()
                        .eq(ChatHistory::getUserId, userId)
                        .eq(ChatHistory::getSessionId, sessionId)
                        .ne(ChatHistory::getId, historyId)
                        .ne(ChatHistory::getResponse, "PENDING")
                        .orderByDesc(ChatHistory::getCreateTime)
                        .last("LIMIT " + maxHistoryMessages));
            }

            // 3. 构建Prompt (RAG流程)
            final List<OllamaChatRequest.Message> messages;
            Optional<String> knowledgeContextOpt = knowledgeService.search(userQuestion);
            if (knowledgeContextOpt.isPresent()) {
                log.info("Session {}: 知识库命中！将使用增强型Prompt。", sessionId);
                messages = promptEngine.buildChatMessagesWithKnowledge(histories, knowledgeContextOpt.get(), userQuestion);
            } else {
                log.info("Session {}: 知识库未命中。使用标准对话模式。", sessionId);
                messages = promptEngine.buildChatMessages(histories, userQuestion);
            }

//            // 打印message列表
//            try {
//                log.info("Session {}: 即将发送给LLM的完整消息列表:\n{}",
//                        sessionId,
//                        objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(messages));
//            } catch (JsonProcessingException e) {
//                log.warn("无法序列化messages列表进行日志打印", e);
//            }

            // 4. 调用LLM
            OllamaChatRequest ollamaRequest = OllamaChatRequest.builder()
                    .model(llmModel)
                    .messages(messages)
                    .stream(true)
                    .build();

            ollamaClient.streamChat(ollamaRequest, (jsonLine) -> {
                if (stopFlag.get()) return;
                try {
                    com.fasterxml.jackson.databind.JsonNode node = objectMapper.readTree(jsonLine);
                    String content = "";
                    if (node.has("message") && node.get("message").has("content")) {
                        content = node.get("message").get("content").asText();
                    } else if (node.has("response")) {
                        content = node.get("response").asText();
                    }

                    if (content != null && !content.isEmpty()) {
                        fullResponse.append(content);
                        ChatResponseChunkVO chunk = new ChatResponseChunkVO("CHUNK", content, sessionId, historyId);
                        emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(chunk)));
                    }

                    if (node.has("done") && node.get("done").asBoolean()) {
                        stopFlag.set(true);
                    }
                } catch (IOException e) {
                    stopFlag.set(true);
                    throw new RuntimeException("SSE send error", e);
                }
            }, stopFlag);

            if (!stopFlag.get() && !isEmitterCompleted(emitter)) {
                ChatResponseChunkVO doneChunk = new ChatResponseChunkVO("DONE", null, sessionId, historyId);
                emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(doneChunk)));
            }

        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            if (!isEmitterCompleted(emitter)) {
                emitter.complete();
            }
            log.info("Background task for session {} finished.", sessionId);

            if (fullResponse.length() > 0) {
                String finalAnswer = fullResponse.toString();

                // 5. 异步更新数据库
                updateChatHistoryAsync(historyId, finalAnswer);

                // 6. 将问答结果存入Redis缓存
                redisTemplate.opsForValue().set(cacheKey, finalAnswer, QA_CACHE_TTL, QA_CACHE_TTL_UNIT);
                log.info("Session {}: 已将问答结果存入Redis缓存，Key: {}", sessionId, cacheKey);

                // 7. 将新对话存入Redis会话历史
                ChatHistory currentTurn = new ChatHistory();
                currentTurn.setPrompt(userQuestion);
                currentTurn.setResponse(finalAnswer);

                redisTemplate.opsForList().leftPush(sessionKey, currentTurn);
                redisTemplate.expire(sessionKey, SESSION_HISTORY_TTL, SESSION_HISTORY_TTL_UNIT);
                log.info("Session {}: 已将会话历史存入Redis，Key: {}", sessionId, sessionKey);

            } else {
                updateChatHistoryAsync(historyId, "CANCELED OR NO RESPONSE");
            }
        }
    }

    private boolean isEmitterCompleted(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().comment("health-check"));
            return false;
        } catch (Exception e) {
            log.debug("Emitter already completed or broken: {}", e.getMessage());
            return true;
        }
    }

    @Override
    public void stopStream(String sessionId) {
        SseEmitter emitter = sseSessionManager.get(sessionId);
        if (emitter == null) {
            throw new ServiceException("指定的会话不存在或已结束", 404);
        }
        emitter.complete();
        log.info("Stop signal sent to session: {}. Emitter completed.", sessionId);
    }

    @Async("taskExecutor") // 确保您有一个名为"taskExecutor"的线程池Bean
    public void updateChatHistoryAsync(Long historyId, String fullResponse) {
        try {
            log.info("Attempting to update history ID {} with response.", historyId);
            ChatHistory chatHistory = new ChatHistory();
            chatHistory.setId(historyId);
            chatHistory.setResponse(fullResponse);
            chatHistory.setUpdateTime(LocalDateTime.now());
            int updatedRows = chatHistoryMapper.updateById(chatHistory);
            if (updatedRows > 0) {
                log.info("聊天历史记录 {} 更新完成。", historyId);
            } else {
                log.warn("更新聊天历史记录 {} 失败，记录可能已被删除。", historyId);
            }
        } catch (Exception e) {
            log.error("异步更新聊天历史记录 {} 失败: {}", historyId, e.getMessage(), e);
        }
    }

    @PreDestroy
    public void shutdownExecutor() {
        log.info("Shutting down LLM executor service...");
        llmExecutor.shutdown();
        try {
            if (!llmExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                log.warn("LLM executor did not terminate in 5 seconds, forcing shutdown.");
                llmExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            llmExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}