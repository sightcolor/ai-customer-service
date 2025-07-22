package studio.jiangnan.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.hash.Hashing;
import feign.Response; // 导入 feign.Response
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import studio.jiangnan.admin.service.IKnowledgeService;
import studio.jiangnan.common.exception.ServiceException;
import studio.jiangnan.system.client.GeminiApiClient;
import studio.jiangnan.system.client.gemini.Content;
import studio.jiangnan.system.client.gemini.GeminiRequest;
import studio.jiangnan.system.client.gemini.Part;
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
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements IChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);

    // --- 所有字段定义保持不变 ---
    private final RedisTemplate<String, Object> redisTemplate;
    private final IKnowledgeService knowledgeService;
    private final OllamaClient ollamaClient;
    private final PromptEngine promptEngine;
    private final ChatHistoryMapper chatHistoryMapper;
    private final ObjectMapper objectMapper;
    private final SseSessionManager sseSessionManager;
    private final GeminiApiClient geminiApiClient;

    private final ExecutorService llmExecutor = Executors.newCachedThreadPool(
            r -> new Thread(r, "llm-stream-pool-" + r.hashCode()));

    @Value("${llm.model}")
    private String llmModel;
    @Value("${llm.max-history-messages}")
    private int maxHistoryMessages;
    @Value("${llm.cache.lfu.max-size:10000}")
    private long lfuCacheMaxSize;

    @Value("${gemini.api.key}")
    private String geminiApiKey;
    @Value("${gemini.api.model}")
    private String geminiModel;

    private static final String QA_CACHE_DATA_PREFIX = "qa:data:";
    private static final String QA_FREQUENCY_ZSET_KEY = "qa:frequency_zset";
    private static final String SESSION_HISTORY_PREFIX = "session:history:";
    private static final long SESSION_HISTORY_TTL = 30;
    private static final TimeUnit SESSION_HISTORY_TTL_UNIT = TimeUnit.MINUTES;


    // startStreamingChat 方法保持不变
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
                log.error("!!! UNCAUGHT EXCEPTION in processChatStream for session {} !!!", finalSessionId, e);

                if (!isEmitterCompleted(emitter)) {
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

        // 缓存检查逻辑
        String questionHash = Hashing.sha256().hashString(userQuestion, StandardCharsets.UTF_8).toString();
        String cachedAnswer = checkAndIncrementLfuCache(questionHash);

        if (cachedAnswer != null) {
            log.info("Session {}: 命中LFU问答缓存！直接从Redis返回。", sessionId);
            try {
                ChatResponseChunkVO chunk = new ChatResponseChunkVO("CHUNK", cachedAnswer, sessionId, null);
                emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(chunk)));
            } catch (IOException e) {
                log.error("发送缓存答案时出错: {}", e.getMessage());
            } finally {
                // 缓存的回答也是一次性发完，所以直接结束
                emitter.complete();
            }
            return;
        }

        // 创建占位历史记录
        log.info("Cache miss. Starting full chat process for session {}", sessionId);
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

        try {
            Optional<String> knowledgeContextOpt = knowledgeService.search(userQuestion);

            if (knowledgeContextOpt.isPresent()) {
                log.info("Session {}: 知识库命中！将使用Ollama增强型Prompt进行流式应答。", sessionId);
                callOllamaStream(userId, sessionId, historyId, userQuestion, knowledgeContextOpt.get(), emitter, fullResponse, stopFlag);
            } else {
                // [核心修改] 调用新的流式 Gemini 方法
                log.info("Session {}: 知识库未命中。将调用Gemini API进行【流式】应答。", sessionId);
                askGeminiStream(userQuestion, sessionId, userId, historyId, emitter, fullResponse, stopFlag);
            }

        } catch (Exception e) {
            log.error("在处理聊天流时发生异常: " + e.getMessage(), e);
            throw new RuntimeException(e);
        } finally {
            // [核心修改] 统一在这里完成流的关闭和数据保存
            if (!isEmitterCompleted(emitter)) {
                try {
                    ChatResponseChunkVO doneChunk = new ChatResponseChunkVO("DONE", null, sessionId, historyId);
                    emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(doneChunk)));
                } catch (IOException e) {
                    log.warn("Failed to send final DONE signal for session {}: {}", sessionId, e.getMessage());
                } finally {
                    emitter.complete();
                }
            }
            log.info("Background task for session {} finished.", sessionId);

            if (fullResponse.length() > 0) {
                String sanitizedAnswer = new String(fullResponse.toString().getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
                updateChatHistoryAsync(historyId, sanitizedAnswer);
                addAnswerToLfuCache(questionHash, sanitizedAnswer);

                ChatHistory currentTurn = new ChatHistory();
                currentTurn.setPrompt(userQuestion);
                currentTurn.setResponse(sanitizedAnswer);
                String sessionKey = SESSION_HISTORY_PREFIX + sessionId;
                redisTemplate.opsForList().leftPush(sessionKey, currentTurn);
                redisTemplate.expire(sessionKey, SESSION_HISTORY_TTL, SESSION_HISTORY_TTL_UNIT);
            } else {
                updateChatHistoryAsync(historyId, "CANCELED OR NO RESPONSE");
            }
        }
    }

    /**
     * [最终修正版] 调用 Gemini API 并以流式处理其响应，并优雅处理客户端断连。
     */
    private void askGeminiStream(String userQuestion, String sessionId, Long userId, Long historyId,
                                 SseEmitter emitter, StringBuilder fullResponse, AtomicBoolean stopFlag) {

        log.info("准备调用 Gemini 流式 API, Model: {}, Session: {}", geminiModel, sessionId);

        List<ChatHistory> histories = loadHistories(userId, sessionId, historyId);
        List<Content> contents = buildGeminiContents(histories, userQuestion);
        GeminiRequest request = new GeminiRequest(contents);

        try (Response response = geminiApiClient.streamGenerateContent(geminiModel, request, geminiApiKey)) {
            if (response.status() != 200) {
                String errorBody = "No response body";
                if (response.body() != null) {
                    try (InputStream errorStream = response.body().asInputStream()) {
                        java.io.ByteArrayOutputStream result = new java.io.ByteArrayOutputStream();
                        byte[] buffer = new byte[1024];
                        int length;
                        while ((length = errorStream.read(buffer)) != -1) {
                            result.write(buffer, 0, length);
                        }
                        errorBody = result.toString(StandardCharsets.UTF_8.name());
                    }
                }
                throw new ServiceException("调用 Gemini API 失败，状态码: " + response.status() + ", 错误: " + errorBody);
            }

            InputStream inputStream = response.body().asInputStream();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null && !stopFlag.get()) {
                    if (line.trim().startsWith("\"text\":")) {
                        String textChunk = line.substring(line.indexOf(":") + 1).trim();
                        textChunk = textChunk.replaceAll("^\"|\",?$|\"$", "");
                        textChunk = org.apache.commons.text.StringEscapeUtils.unescapeJson(textChunk);

                        if (!textChunk.isEmpty()) {
                            fullResponse.append(textChunk);
                            ChatResponseChunkVO chunkVO = new ChatResponseChunkVO("CHUNK", textChunk, sessionId, historyId);
                            // [关键] 在发送前检查 emitter 状态
                            if (isEmitterCompleted(emitter)) {
                                log.warn("Session {} 的 Emitter 已关闭，停止发送数据。", sessionId);
                                break; // 退出循环
                            }
                            emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(chunkVO)));
                        }
                    }
                }
            }
        } catch (IOException e) {
            // [核心修改] 这是最关键的修改
            // 捕获到 IOException，极有可能是客户端主动断开了连接。
            // 我们不应将其视为一个服务端错误，而应视为一个正常的操作结束信号。
            log.warn("在向 Session {} 推送数据时发生 IO 异常（可能客户端已断开连接）: {}", sessionId, e.getMessage());
            // 我们在这里什么都不做，不抛出新的异常，让方法自然结束。
            // 外层的 finally 块会负责保存已收到的部分数据。
        } catch (Exception e) {
            // 捕获其他非 IO 异常（如 ServiceException, NullPointerException 等）
            log.error("调用 Gemini 流式 API 时发生非 IO 严重错误", e);
            // 对于这些真正的错误，我们才向上抛出
            if (e instanceof ServiceException) {
                throw (ServiceException) e;
            }
            throw new RuntimeException("处理Gemini流时发生未知错误", e);
        }
    }

    private List<ChatHistory> loadHistories(Long userId, String sessionId, Long currentHistoryId) {
        String sessionKey = SESSION_HISTORY_PREFIX + sessionId;
        List<Object> historyObjects = redisTemplate.opsForList().range(sessionKey, 0, maxHistoryMessages - 1);
        if (!CollectionUtils.isEmpty(historyObjects)) {
            return historyObjects.stream()
                    .map(obj -> objectMapper.convertValue(obj, ChatHistory.class))
                    .collect(Collectors.toList());
        }
        return chatHistoryMapper.selectList(new LambdaQueryWrapper<ChatHistory>()
                .eq(ChatHistory::getUserId, userId)
                .eq(ChatHistory::getSessionId, sessionId)
                .ne(ChatHistory::getId, currentHistoryId)
                .ne(ChatHistory::getResponse, "PENDING")
                .orderByDesc(ChatHistory::getCreateTime)
                .last("LIMIT " + maxHistoryMessages));
    }


    private List<Content> buildGeminiContents(List<ChatHistory> histories, String userQuestion) {
        List<Content> contents = new ArrayList<>();
        for (int i = histories.size() - 1; i >= 0; i--) {
            ChatHistory history = histories.get(i);
            contents.add(new Content("user", Arrays.asList(new Part(history.getPrompt()))));
            contents.add(new Content("model", Arrays.asList(new Part(history.getResponse()))));
        }
        contents.add(new Content("user", Arrays.asList(new Part(userQuestion))));
        return contents;
    }

    private void callOllamaStream(Long userId, String sessionId, Long historyId, String userQuestion, String knowledgeContext, SseEmitter emitter, StringBuilder fullResponse, AtomicBoolean stopFlag) throws IOException {
        List<ChatHistory> histories = loadHistories(userId, sessionId, historyId);
        final List<OllamaChatRequest.Message> messages = promptEngine.buildChatMessagesWithKnowledge(histories, knowledgeContext, userQuestion);
        OllamaChatRequest ollamaRequest = OllamaChatRequest.builder()
                .model(llmModel)
                .messages(messages)
                .stream(true)
                .build();

        ollamaClient.streamChat(ollamaRequest, (jsonLine) -> {
            if (stopFlag.get()) return;
            try {
                JsonNode node = objectMapper.readTree(jsonLine);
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
    }

    private String checkAndIncrementLfuCache(String questionHash) {
        String dataKey = QA_CACHE_DATA_PREFIX + questionHash;
        Object rawValue = redisTemplate.opsForValue().get(dataKey);

        if (rawValue == null) {
            return null;
        }

        String answer;
        try {
            answer = objectMapper.convertValue(rawValue, String.class);
        } catch (IllegalArgumentException e) {
            log.error("Failed to convert cached value to String. Raw value: {}", rawValue, e);
            redisTemplate.delete(dataKey);
            redisTemplate.opsForZSet().remove(QA_FREQUENCY_ZSET_KEY, questionHash);
            return null;
        }

        llmExecutor.execute(() -> {
            try {
                redisTemplate.opsForZSet().incrementScore(QA_FREQUENCY_ZSET_KEY, questionHash, 1.0);
            } catch (Exception e) {
                log.error("Failed to increment LFU score for hash: {}", questionHash, e);
            }
        });

        return answer;
    }

    private void addAnswerToLfuCache(String questionHash, String answer) {
        String luaScript =
                "-- KEYS[1]: 频率ZSET的key, ARGV[1]: 答案(JSON), ARGV[2]: hash(JSON), ARGV[3]: max-size(JSON)\n" +
                        "local hash_val = cjson.decode(ARGV[2])\n" +
                        "local max_size_str = cjson.decode(ARGV[3])\n" +
                        "local maxSize = tonumber(max_size_str)\n" +
                        "if maxSize == nil then maxSize = 10000 end\n" +
                        "local currentSize = redis.call('ZCARD', KEYS[1])\n" +
                        "if currentSize >= maxSize then\n" +
                        "    local victims = redis.call('ZRANGE', KEYS[1], 0, 0)\n" +
                        "    if victims and #victims > 0 then\n" +
                        "        local victim_json = victims[1]\n" +
                        "        local victim_hash = cjson.decode(victim_json)\n" +
                        "        redis.call('ZREM', KEYS[1], victim_json)\n" +
                        "        redis.call('DEL', 'qa:data:' .. victim_hash)\n" +
                        "    end\n" +
                        "end\n" +
                        "redis.call('SET', 'qa:data:' .. hash_val, ARGV[1])\n" +
                        "redis.call('ZADD', KEYS[1], 1, ARGV[2])\n" +
                        "return 1";

        try {
            final long SAFE_DEFAULT_MAX_SIZE = 10000L;
            long effectiveMaxSize = this.lfuCacheMaxSize > 0 ? this.lfuCacheMaxSize : SAFE_DEFAULT_MAX_SIZE;
            String maxsizeStr = String.valueOf(effectiveMaxSize);

            if (this.lfuCacheMaxSize <= 0) {
                log.warn("Configuration 'llm.cache.lfu.max-size' is not a valid positive number (was {}), " +
                        "falling back to safe default: {}.", this.lfuCacheMaxSize, SAFE_DEFAULT_MAX_SIZE);
            }

            redisTemplate.execute(
                    new DefaultRedisScript<>(luaScript, Long.class),
                    Arrays.asList(QA_FREQUENCY_ZSET_KEY),
                    answer, questionHash, maxsizeStr
            );
        } catch (Exception e) {
            log.error("Failed to add answer to LFU cache with PROD Lua script. Hash: {}", questionHash, e);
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