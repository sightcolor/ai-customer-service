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
import reactor.core.publisher.Flux;
import studio.jiangnan.admin.service.IKnowledgeService;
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
import java.util.stream.Collectors;

/**
 * 聊天核心业务实现 (桥接模型 - 使用blockLast的最终修复版)
 * 核心修复：使用 .blockLast() 终端操作符来阻塞当前工作线程，
 * 直到响应式流完成，从而正确地桥接响应式世界和阻塞的SseEmitter。
 */
@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements IChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);

    // --- 依赖注入 ---
    private final RedisTemplate<String, Object> redisTemplate;
    private final IKnowledgeService knowledgeService;
    private final OllamaClient ollamaClient;
    private final PromptEngine promptEngine;
    private final ChatHistoryMapper chatHistoryMapper;
    private final ObjectMapper objectMapper;
    private final SseSessionManager sseSessionManager;

    // --- 线程池 ---
    private final ExecutorService llmExecutor = Executors.newCachedThreadPool(
            r -> new Thread(r, "llm-stream-pool-" + r.hashCode()));

    // --- 配置项 ---
    @Value("${llm.model}")
    private String llmModel;
    @Value("${llm.max-history-messages}")
    private int maxHistoryMessages;

    // --- 缓存常量 ---
    private static final String QA_CACHE_PREFIX = "qa:";
    private static final long QA_CACHE_TTL = 1;
    private static final TimeUnit QA_CACHE_TTL_UNIT = TimeUnit.HOURS;
    private static final String SESSION_HISTORY_PREFIX = "session:history:";
    private static final long SESSION_HISTORY_TTL = 30;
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
        chatRequestDTO.setSessionId(finalSessionId);

        sseSessionManager.add(finalSessionId, emitter);

        Runnable cleanup = () -> {
            log.info("Cleaning up SSE session: {}", finalSessionId);
            sseSessionManager.remove(finalSessionId);
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError((e) -> {
            log.error("SSE emitter error for session {}: {}", finalSessionId, e.getMessage());
            cleanup.run();
        });

        llmExecutor.execute(() -> {
            try {
                processChatStream(chatRequestDTO, userId, emitter);
            } catch (Exception e) {
                // 如果是因客户端断开连接导致的，这是预期的行为，可以只打一个警告日志
                if (e.getCause() instanceof IOException) {
                    log.warn("Stream processing was likely interrupted by client disconnection for session {}: {}", finalSessionId, e.getMessage());
                } else {
                    log.error("处理聊天流时发生顶层异常, session {}", finalSessionId, e);
                }
                // 确保无论如何都关闭 Emitter
                if (!isEmitterCompleted(emitter)) {
                    emitter.completeWithError(e);
                }
            }
        });

        return emitter;
    }

    private void processChatStream(ChatRequestDTO chatRequestDTO, Long userId, SseEmitter emitter) {
        final String userQuestion = chatRequestDTO.getPrompt();
        final String sessionId = chatRequestDTO.getSessionId();

        // 1. 检查问答缓存
        String questionHash = Hashing.sha256().hashString(userQuestion, StandardCharsets.UTF_8).toString();
        String cacheKey = QA_CACHE_PREFIX + questionHash;
        String cachedAnswer = (String) redisTemplate.opsForValue().get(cacheKey);

        if (cachedAnswer != null) {
            log.info("Session {}: 命中缓存，直接返回。", sessionId);
            try {
                sendChunk(emitter, cachedAnswer, sessionId, null);
                sendDone(emitter, sessionId, null);
            } catch (Exception e) {
                // Emitter is handled in finally block
            } finally {
                emitter.complete();
            }
            return;
        }

        // --- 缓存未命中 ---
        // 2. 创建数据库占位符
        ChatHistory placeholder = createPlaceholderHistory(chatRequestDTO, userId);
        Long historyId = placeholder.getId();

        // 3. 构建Prompt
        List<OllamaChatRequest.Message> messages = buildMessages(chatRequestDTO, userId, historyId);
        OllamaChatRequest ollamaRequest = OllamaChatRequest.builder()
                .model(llmModel).messages(messages).stream(true).build();

        final StringBuilder fullResponse = new StringBuilder();

        try {
            // 【最终修复】使用doOn...系列副作用操作符，并以.blockLast()结束。
            ollamaClient.streamChat(ollamaRequest)
                    .map(ollamaClient::parseContentFromChunk)
                    .filter(content -> !content.isEmpty())
                    .doOnNext(content -> { // doOnNext用于处理每个元素
                        try {
                            fullResponse.append(content);
                            sendChunk(emitter, content, sessionId, historyId);
                        } catch (IOException e) {
                            // 这个异常通常意味着客户端关闭了连接，我们需要向上抛出以中断流
                            throw new RuntimeException("SSE send failed, likely client disconnected.", e);
                        }
                    })
                    .doOnError(error -> { // doOnError用于处理错误
                        log.error("Ollama流处理失败, session {}", sessionId, error);
                        try {
                            sendError(emitter, "LLM服务处理时发生错误: " + error.getMessage(), sessionId);
                        } catch (Exception e) { /* ignore */ }
                    })
                    .blockLast(); // 关键！阻塞当前线程(llmExecutor的线程)，直到流完成或出错。

            // 如果流正常完成，发送DONE事件
            log.info("Ollama流正常结束, session {}", sessionId);
            sendDone(emitter, sessionId, historyId);

        } catch (IOException e) {
            throw new RuntimeException(e);
        } finally {
            // 无论成功还是失败，都确保关闭emitter并执行后续任务
            if (!isEmitterCompleted(emitter)) {
                emitter.complete();
            }
            handlePostStreamTasks(historyId, fullResponse.toString(), cacheKey, userQuestion, sessionId);
        }
    }

    private boolean isEmitterCompleted(SseEmitter emitter) {
        try {
            // 尝试发送一个注释事件来检查连接是否仍然有效
            emitter.send(SseEmitter.event().comment("health-check"));
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    // --- 辅助方法 ---
    private void sendChunk(SseEmitter emitter, String content, String sessionId, Long historyId) throws IOException {
        ChatResponseChunkVO chunk = new ChatResponseChunkVO("CHUNK", content, sessionId, historyId);
        emitter.send(SseEmitter.event().data(serialize(chunk)));
    }

    private void sendDone(SseEmitter emitter, String sessionId, Long historyId) throws IOException {
        ChatResponseChunkVO doneChunk = new ChatResponseChunkVO("DONE", null, sessionId, historyId);
        emitter.send(SseEmitter.event().data(serialize(doneChunk)));
    }

    private void sendError(SseEmitter emitter, String errorMessage, String sessionId) throws IOException {
        ChatResponseChunkVO errorChunk = new ChatResponseChunkVO("ERROR", errorMessage, sessionId, null);
        emitter.send(SseEmitter.event().name("error").data(serialize(errorChunk)));
    }

    private ChatHistory createPlaceholderHistory(ChatRequestDTO chatRequestDTO, Long userId) {
        ChatHistory placeholderHistory = new ChatHistory();
        placeholderHistory.setUserId(userId);
        placeholderHistory.setSessionId(chatRequestDTO.getSessionId());
        placeholderHistory.setPrompt(chatRequestDTO.getPrompt());
        placeholderHistory.setResponse("PENDING");
        placeholderHistory.setCreateTime(LocalDateTime.now());
        placeholderHistory.setUpdateTime(LocalDateTime.now());
        chatHistoryMapper.insert(placeholderHistory);
        return placeholderHistory;
    }

    private List<OllamaChatRequest.Message> buildMessages(ChatRequestDTO chatRequestDTO, Long userId, Long currentHistoryId) {
        String sessionKey = SESSION_HISTORY_PREFIX + chatRequestDTO.getSessionId();
        List<ChatHistory> histories;
        List<Object> historyObjects = redisTemplate.opsForList().range(sessionKey, 0, maxHistoryMessages - 1);
        if (!CollectionUtils.isEmpty(historyObjects)) {
            histories = historyObjects.stream().map(obj -> objectMapper.convertValue(obj, ChatHistory.class)).collect(Collectors.toList());
        } else {
            histories = chatHistoryMapper.selectList(new LambdaQueryWrapper<ChatHistory>()
                    .eq(ChatHistory::getUserId, userId).eq(ChatHistory::getSessionId, chatRequestDTO.getSessionId())
                    .ne(ChatHistory::getId, currentHistoryId).ne(ChatHistory::getResponse, "PENDING")
                    .orderByDesc(ChatHistory::getCreateTime).last("LIMIT " + maxHistoryMessages));
        }
        Optional<String> knowledgeContextOpt = knowledgeService.search(chatRequestDTO.getPrompt(), userId);
        if (knowledgeContextOpt.isPresent()) {
            return promptEngine.buildChatMessagesWithKnowledge(histories, knowledgeContextOpt.get(), chatRequestDTO.getPrompt());
        } else {
            return promptEngine.buildChatMessages(histories, chatRequestDTO.getPrompt());
        }
    }

    private String serialize(Object object) {
        try {
            return objectMapper.writeValueAsString(object);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize object to JSON", e);
            return "{\"type\":\"ERROR\",\"content\":\"Internal serialization error\"}";
        }
    }

    private void handlePostStreamTasks(Long historyId, String finalAnswer, String cacheKey, String userQuestion, String sessionId) {
        if (finalAnswer != null && !finalAnswer.isEmpty()) {
            updateChatHistoryAsync(historyId, finalAnswer);
            redisTemplate.opsForValue().set(cacheKey, finalAnswer, QA_CACHE_TTL, QA_CACHE_TTL_UNIT);
            log.info("Session {}: 已将问答结果存入Redis缓存", sessionId);
            ChatHistory currentTurn = new ChatHistory();
            currentTurn.setPrompt(userQuestion);
            currentTurn.setResponse(finalAnswer);
            String sessionKey = SESSION_HISTORY_PREFIX + sessionId;
            redisTemplate.opsForList().leftPush(sessionKey, currentTurn);
            redisTemplate.expire(sessionKey, SESSION_HISTORY_TTL, SESSION_HISTORY_TTL_UNIT);
            log.info("Session {}: 已将会话历史存入Redis", sessionId);
        } else {
            updateChatHistoryAsync(historyId, "CANCELED OR NO RESPONSE");
        }
    }

    @Async("taskExecutor")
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

    @Override
    public void stopStream(String sessionId) {
        SseEmitter emitter = sseSessionManager.get(sessionId);
        if (emitter != null) {
            emitter.complete();
            log.info("Stop signal sent to session: {}. Emitter completed.", sessionId);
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