package studio.jiangnan.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import studio.jiangnan.common.exception.ServiceException;
import studio.jiangnan.system.client.OllamaChatRequest;
import studio.jiangnan.system.client.OllamaClient;
import studio.jiangnan.system.client.PromptEngine;
import studio.jiangnan.system.domain.ChatHistory;
import studio.jiangnan.system.dto.ChatRequestDTO;
import studio.jiangnan.system.manager.SseSessionManager;
import studio.jiangnan.system.mapper.ChatHistoryMapper;
import studio.jiangnan.system.service.IChatService;
import studio.jiangnan.system.service.IKnowledgeService;
import studio.jiangnan.system.vo.ChatResponseChunkVO;

import javax.annotation.PreDestroy;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional; // 【新增】引入Optional
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 聊天核心业务实现
 * 编排整个问答流程，处理真正的异步流式数据推送。
 */
@Service
public class ChatServiceImpl implements IChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);

    // 注入知识库服务接口
    private final IKnowledgeService knowledgeService;

    private final ExecutorService llmExecutor = Executors.newCachedThreadPool(
            r -> new Thread(r, "llm-stream-pool-" + r.hashCode()));

    private final OllamaClient ollamaClient;
    private final PromptEngine promptEngine;
    private final ChatHistoryMapper chatHistoryMapper;
    private final ObjectMapper objectMapper;
    private final SseSessionManager sseSessionManager;

    @Value("${llm.model}")
    private String llmModel;

    @Value("${llm.max-history-messages}")
    private int maxHistoryMessages;

    @Autowired
    public ChatServiceImpl(OllamaClient ollamaClient,
                           PromptEngine promptEngine,
                           ChatHistoryMapper chatHistoryMapper,
                           ObjectMapper objectMapper,
                           SseSessionManager sseSessionManager,
                           IKnowledgeService knowledgeService) { // 注入接口而非实现类
        this.ollamaClient = ollamaClient;
        this.promptEngine = promptEngine;
        this.chatHistoryMapper = chatHistoryMapper;
        this.objectMapper = objectMapper;
        this.sseSessionManager = sseSessionManager;
        this.knowledgeService = knowledgeService;
    }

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
        ChatHistory placeholderHistory = new ChatHistory();
        placeholderHistory.setUserId(userId);
        placeholderHistory.setSessionId(sessionId);
        placeholderHistory.setPrompt(chatRequestDTO.getPrompt());
        placeholderHistory.setResponse("PENDING");
        placeholderHistory.setCreateTime(LocalDateTime.now());
        placeholderHistory.setUpdateTime(LocalDateTime.now());
        chatHistoryMapper.insert(placeholderHistory);
        Long historyId = placeholderHistory.getId();

        StringBuilder fullResponse = new StringBuilder();

        try {
            List<ChatHistory> histories = chatHistoryMapper.selectList(new LambdaQueryWrapper<ChatHistory>()
                    .eq(ChatHistory::getUserId, userId)
                    .eq(ChatHistory::getSessionId, sessionId)
                    .ne(ChatHistory::getId, historyId)
                    .ne(ChatHistory::getResponse, "PENDING")
                    .orderByDesc(ChatHistory::getCreateTime)
                    .last("LIMIT " + maxHistoryMessages));

            final String userQuestion = chatRequestDTO.getPrompt();
            final List<OllamaChatRequest.Message> messages;

            // 1. 检索知识库
            Optional<String> knowledgeContextOpt = knowledgeService.search(userQuestion);

            // 2. 根据检索结果，选择不同的Prompt构建策略
            if (knowledgeContextOpt.isPresent()) {
                // 如果命中知识库，使用增强型Prompt
                log.info("Session {}: 知识库命中！将使用增强型Prompt。", sessionId);
                messages = promptEngine.buildChatMessagesWithKnowledge(histories, knowledgeContextOpt.get(), userQuestion);
            } else {
                // 如果未命中，沿用旧的标准对话逻辑
                log.info("Session {}: 知识库未命中。使用标准对话模式。", sessionId);
                messages = promptEngine.buildChatMessages(histories, userQuestion);
            }

            OllamaChatRequest ollamaRequest = OllamaChatRequest.builder()
                    .model(llmModel)
                    .messages(messages) // <-- 使用构建好的messages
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
                updateChatHistoryAsync(historyId, fullResponse.toString());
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