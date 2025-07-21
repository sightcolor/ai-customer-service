package studio.jiangnan.chat.serviceImpl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.hash.Hashing;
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
import studio.jiangnan.chat.client.GeminiApiClient;
import studio.jiangnan.chat.client.OllamaChatRequest;
import studio.jiangnan.chat.client.OllamaClient;
import studio.jiangnan.chat.client.PromptEngine;
import studio.jiangnan.chat.client.gemini.Content;
import studio.jiangnan.chat.client.gemini.GeminiRequest;
import studio.jiangnan.chat.client.gemini.GeminiResponse;
import studio.jiangnan.chat.client.gemini.Part;
import studio.jiangnan.chat.dto.ChatRequestDTO;
import studio.jiangnan.chat.manager.SseSessionManager;
import studio.jiangnan.chat.service.IChatService;
import studio.jiangnan.chat.vo.ChatResponseChunkVO;
import studio.jiangnan.common.core.R;
import studio.jiangnan.common.exception.ServiceException;
import studio.jiangnan.history.client.HistoryClient;
import studio.jiangnan.history.domain.ChatHistory;
import studio.jiangnan.history.dto.HistoryCreateDTO;
import studio.jiangnan.history.dto.HistoryUpdateDTO;
import studio.jiangnan.knowledge.client.KnowledgeClient;

import javax.annotation.PreDestroy;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * 聊天核心业务实现 (微服务改造最终版)
 */
@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements IChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);

    // --- 核心依赖 ---
    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;
    private final SseSessionManager sseSessionManager;

    // --- 大模型客户端 ---
    private final OllamaClient ollamaClient;
    private final GeminiApiClient geminiApiClient;
    private final PromptEngine promptEngine;

    // --- 远程服务客户端 (Feign) ---
    private final KnowledgeClient knowledgeClient;
    private final HistoryClient historyClient;

    private final ExecutorService llmExecutor = Executors.newCachedThreadPool(
            r -> new Thread(r, "llm-stream-pool-" + r.hashCode()));

    // --- 配置注入 ---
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

    // --- 常量 ---
    private static final String QA_CACHE_DATA_PREFIX = "qa:data:";
    private static final String QA_FREQUENCY_ZSET_KEY = "qa:frequency_zset";
    private static final String SESSION_HISTORY_PREFIX = "session:history:";
    private static final long SESSION_HISTORY_TTL = 30;
    private static final TimeUnit SESSION_HISTORY_TTL_UNIT = TimeUnit.MINUTES;


    @Override
    public SseEmitter startStreamingChat(ChatRequestDTO chatRequestDTO, Long userId) {
        final SseEmitter emitter = new SseEmitter(300_000L);
        String sessionId = chatRequestDTO.getSessionId();
        if (sessionId == null || sessionId.trim().isEmpty()) {
            sessionId = UUID.randomUUID().toString();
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
                handleStreamError(e, emitter, finalSessionId);
            }
        });
        return emitter;
    }

    private void processChatStream(ChatRequestDTO chatRequestDTO, Long userId, SseEmitter emitter, String sessionId, AtomicBoolean stopFlag) {
        final String userQuestion = chatRequestDTO.getPrompt();
        String questionHash = Hashing.sha256().hashString(userQuestion, StandardCharsets.UTF_8).toString();

        String cachedAnswer = checkAndIncrementLfuCache(questionHash);
        if (cachedAnswer != null) {
            log.info("Session {}: 命中LFU问答缓存！", sessionId);
            try {
                sendChunk(emitter, "CHUNK", cachedAnswer, sessionId, null);
                sendChunk(emitter, "DONE", null, sessionId, null);
            } catch (IOException e) {
                log.error("发送缓存答案时出错: {}", e.getMessage());
            } finally {
                emitter.complete();
            }
            return;
        }

        log.info("Cache miss. Starting full chat process for session {}", sessionId);
        HistoryCreateDTO placeholderDto = new HistoryCreateDTO(userId, sessionId, userQuestion, "PENDING");
        R<Long> createResult = historyClient.createHistory(placeholderDto);
        if (!createResult.isSuccess()) {
            throw new ServiceException("创建占位历史记录失败: " + createResult.getMessage());
        }
        Long historyId = createResult.getData();

        StringBuilder fullResponse = new StringBuilder();
        try {
            R<String> searchResult = knowledgeClient.search(userQuestion);
            if (!searchResult.isSuccess()) {
                log.warn("调用知识库服务失败: {}", searchResult.getMessage());
            }
            Optional<String> knowledgeContextOpt = Optional.ofNullable(searchResult.getData());
            List<ChatHistory> histories = getChatHistories(userId, sessionId);

            if (knowledgeContextOpt.isPresent() && !knowledgeContextOpt.get().isEmpty()) {
                log.info("Session {}: 知识库命中！使用Ollama增强型Prompt。", sessionId);
                callOllamaStream(histories, knowledgeContextOpt.get(), userQuestion, emitter, fullResponse, stopFlag, sessionId, historyId);
            } else {
                log.info("Session {}: 知识库未命中。调用Gemini API。", sessionId);
                String geminiAnswer = askGemini(userQuestion);
                fullResponse.append(geminiAnswer);
                sendChunk(emitter, "CHUNK", geminiAnswer, sessionId, historyId);
                sendChunk(emitter, "DONE", null, sessionId, historyId);
            }
        } catch (Exception e) {
            // 将内部异常包装，以便 handleStreamError 能获取到根本原因
            throw new RuntimeException("处理聊天流时发生异常", e);
        } finally {
            if (!isEmitterCompleted(emitter)) {
                emitter.complete();
            }
            log.info("Background task for session {} finished.", sessionId);

            if (fullResponse.length() > 0) {
                String finalAnswer = fullResponse.toString();
                String sanitizedAnswer = new String(finalAnswer.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);

                updateChatHistoryAsync(historyId, sanitizedAnswer);
                addAnswerToLfuCache(questionHash, sanitizedAnswer);
                log.info("Session {}: 已将问答结果存入LFU缓存, Hash: {}", sessionId, questionHash);
                updateRedisSessionHistory(userQuestion, sanitizedAnswer, sessionId);
            } else {
                updateChatHistoryAsync(historyId, "CANCELED OR NO RESPONSE");
            }
        }
    }

    private List<ChatHistory> getChatHistories(Long userId, String sessionId) {
        String sessionKey = SESSION_HISTORY_PREFIX + sessionId;
        List<Object> historyObjects = redisTemplate.opsForList().range(sessionKey, 0, maxHistoryMessages - 1);
        if (!CollectionUtils.isEmpty(historyObjects)) {
            log.debug("Session {}: 从Redis加载了 {} 条对话历史。", sessionId, historyObjects.size());
            return historyObjects.stream()
                    .map(obj -> objectMapper.convertValue(obj, ChatHistory.class))
                    .collect(Collectors.toList());
        } else {
            log.debug("Session {}: Redis中无对话历史，通过Feign从历史服务查询。", sessionId);
            R<List<ChatHistory>> historyResult = historyClient.getRecentHistories(userId, sessionId, maxHistoryMessages);
            if (historyResult.isSuccess() && historyResult.getData() != null) {
                List<ChatHistory> histories = historyResult.getData();
                if(!histories.isEmpty()){
                    // 将从数据库查出的历史逆序写入Redis，以保持 leftPush 的顺序
                    Collections.reverse(histories);
                    redisTemplate.opsForList().leftPushAll(sessionKey, histories.toArray());
                    redisTemplate.expire(sessionKey, SESSION_HISTORY_TTL, SESSION_HISTORY_TTL_UNIT);
                }
                Collections.reverse(histories); // 恢复原始顺序返回给业务使用
                return histories;
            }
            return Collections.emptyList();
        }
    }

    @Async("taskExecutor")
    public void updateChatHistoryAsync(Long historyId, String response) {
        if (historyId == null) return;
        try {
            HistoryUpdateDTO updateDTO = new HistoryUpdateDTO(response);
            historyClient.updateHistory(historyId, updateDTO);
            log.info("聊天历史记录 {} 异步更新完成。", historyId);
        } catch (Exception e) {
            log.error("异步更新聊天历史记录 {} 失败: {}", historyId, e.getMessage(), e);
        }
    }

    private void updateRedisSessionHistory(String prompt, String response, String sessionId) {
        ChatHistory currentTurn = new ChatHistory();
        currentTurn.setPrompt(prompt);
        currentTurn.setResponse(response);
        String sessionKey = SESSION_HISTORY_PREFIX + sessionId;
        redisTemplate.opsForList().leftPush(sessionKey, currentTurn);
        redisTemplate.expire(sessionKey, SESSION_HISTORY_TTL, SESSION_HISTORY_TTL_UNIT);
        log.info("Session {}: 已将会话历史存入Redis，Key: {}", sessionId, sessionKey);
    }

    //<editor-fold desc="Helper methods for LLM calls, Caching, SSE handling etc.">
    private void callOllamaStream(List<ChatHistory> histories, String knowledgeContext, String userQuestion, SseEmitter emitter, StringBuilder fullResponse, AtomicBoolean stopFlag, String sessionId, Long historyId) throws IOException {
        final List<OllamaChatRequest.Message> messages = promptEngine.buildChatMessagesWithKnowledge(histories, knowledgeContext, userQuestion);
        OllamaChatRequest ollamaRequest = OllamaChatRequest.builder().model(llmModel).messages(messages).stream(true).build();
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
                    sendChunk(emitter, "CHUNK", content, sessionId, historyId);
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
            sendChunk(emitter, "DONE", null, sessionId, historyId);
        }
    }

    private String askGemini(String userQuestion) {
        log.info("准备调用 Gemini API, Model: {}, Question: '{}'", geminiModel, userQuestion);
        Part part = new Part(userQuestion);
        Content content = new Content(Collections.singletonList(part));
        GeminiRequest request = new GeminiRequest(Collections.singletonList(content));
        try {
            GeminiResponse response = geminiApiClient.generateContent(geminiModel, request, geminiApiKey);
            Optional<String> answerOpt = response.getFirstCandidateText();
            if (answerOpt.isPresent()) {
                log.info("成功从 Gemini 获取回答");
                return answerOpt.get();
            } else {
                log.warn("Gemini API 返回了响应，但没有有效的文本内容。 Response: {}", response);
                throw new ServiceException("模型未能生成有效回答");
            }
        } catch (Exception e) {
            log.error("调用 Gemini API 时发生错误", e);
            throw new ServiceException("调用外部大模型服务失败");
        }
    }

    private void sendChunk(SseEmitter emitter, String type, String content, String sessionId, Long historyId) throws IOException {
        if (!isEmitterCompleted(emitter)) {
            ChatResponseChunkVO chunk = new ChatResponseChunkVO(type, content, sessionId, historyId);
            emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(chunk)));
        }
    }

    private String checkAndIncrementLfuCache(String questionHash) {
        String dataKey = QA_CACHE_DATA_PREFIX + questionHash;
        Object rawValue = redisTemplate.opsForValue().get(dataKey);
        if (rawValue == null) return null;

        String answer;
        try {
            answer = objectMapper.convertValue(rawValue, String.class);
        } catch (Exception e) {
            log.error("Found corrupted cache data for key {}. Deleting it. Error: {}", dataKey, e.getMessage());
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
        String luaScript = "-- KEYS[1]: 频率ZSET的key\n" + "-- ARGV[1]: 答案 (JSON), ARGV[2]: hash (JSON), ARGV[3]: max-size (JSON)\n" + "local hash_val = cjson.decode(ARGV[2])\n" + "local max_size_str = cjson.decode(ARGV[3])\n" + "local maxSize = tonumber(max_size_str)\n" + "if maxSize == nil then maxSize = 10000 end\n" + "local currentSize = redis.call('ZCARD', KEYS[1])\n" + "if currentSize >= maxSize then\n" + "    local victims = redis.call('ZRANGE', KEYS[1], 0, 0)\n" + "    if victims and #victims > 0 then\n" + "        local victim_json = victims[1]\n" + "        local victim_hash = cjson.decode(victim_json)\n" + "        redis.call('ZREM', KEYS[1], victim_json)\n" + "        redis.call('DEL', 'qa:data:' .. victim_hash)\n" + "    end\n" + "end\n" + "redis.call('SET', 'qa:data:' .. hash_val, ARGV[1])\n" + "redis.call('ZADD', KEYS[1], 1, ARGV[2])\n" + "return 1";
        try {
            final long SAFE_DEFAULT_MAX_SIZE = 10000L;
            long effectiveMaxSize = this.lfuCacheMaxSize > 0 ? this.lfuCacheMaxSize : SAFE_DEFAULT_MAX_SIZE;
            String maxsizeStr = String.valueOf(effectiveMaxSize);
            if (this.lfuCacheMaxSize <= 0) {
                log.warn("Config 'llm.cache.lfu.max-size' is not a valid positive number (was {}), fallback to default: {}", this.lfuCacheMaxSize, SAFE_DEFAULT_MAX_SIZE);
            }
            redisTemplate.execute(new DefaultRedisScript<>(luaScript, Long.class), Collections.singletonList(QA_FREQUENCY_ZSET_KEY), answer, questionHash, maxsizeStr);
        } catch (Exception e) {
            log.error("Failed to add answer to LFU cache with PROD Lua script. Hash: {}", questionHash, e);
        }
    }

    private boolean isEmitterCompleted(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().comment("health-check"));
            return false;
        } catch (Exception e) {
            return true;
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

    private void handleStreamError(Exception e, SseEmitter emitter, String sessionId) {
        log.error("!!! UNCAUGHT EXCEPTION in processChatStream for session {} !!!", sessionId, e);
        if (!isEmitterCompleted(emitter)) {
            try {
                String errorMessage = e.getCause() instanceof ServiceException ? e.getCause().getMessage() : "处理请求时发生内部错误";
                sendChunk(emitter, "ERROR", errorMessage, sessionId, null);
            } catch (IOException ioException) {
                // Ignore
            } finally {
                emitter.completeWithError(e);
            }
        }
    }

    @PreDestroy
    public void shutdownExecutor() {
        log.info("Shutting down LLM executor service...");
        llmExecutor.shutdown();
        try {
            if (!llmExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                llmExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            llmExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}