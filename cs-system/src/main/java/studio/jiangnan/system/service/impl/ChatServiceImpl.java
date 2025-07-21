package studio.jiangnan.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
import studio.jiangnan.admin.service.IKnowledgeService;
import studio.jiangnan.common.exception.ServiceException;
import studio.jiangnan.system.client.GeminiApiClient;
import studio.jiangnan.system.client.gemini.Content;
import studio.jiangnan.system.client.gemini.GeminiRequest;
import studio.jiangnan.system.client.gemini.GeminiResponse;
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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * 聊天核心业务实现
 * 集成应用层LFU缓存策略，并添加详细的调试日志来追踪缓存状态。
 * 同时集成 Gemini API 作为外部大模型支持。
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
    private final GeminiApiClient geminiApiClient; // 新增的 Gemini 客户端

    private final ExecutorService llmExecutor = Executors.newCachedThreadPool(
            r -> new Thread(r, "llm-stream-pool-" + r.hashCode()));

    // Ollama 配置
    @Value("${llm.model}")
    private String llmModel;
    @Value("${llm.max-history-messages}")
    private int maxHistoryMessages;
    @Value("${llm.cache.lfu.max-size:10000}")
    private long lfuCacheMaxSize;

    // Gemini 配置
    @Value("${gemini.api.key}")
    private String geminiApiKey;
    @Value("${gemini.api.model}")
    private String geminiModel;

    // 常量定义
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

        // 步骤 1: 检查缓存
        String questionHash = Hashing.sha256().hashString(userQuestion, StandardCharsets.UTF_8).toString();
        String cachedAnswer = checkAndIncrementLfuCache(questionHash);

        if (cachedAnswer != null) {
            log.info("Session {}: 命中LFU问答缓存！直接从Redis返回。", sessionId);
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
            return;
        }

        // 步骤 2: 创建占位的历史记录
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
            // 步骤 3: 检查知识库
            Optional<String> knowledgeContextOpt = knowledgeService.search(userQuestion);

            if (knowledgeContextOpt.isPresent()) {
                // 如果命中了知识库，使用Ollama进行流式应答
                log.info("Session {}: 知识库命中！将使用Ollama增强型Prompt进行流式应答。", sessionId);
                callOllamaStream(userId, sessionId, historyId, userQuestion, knowledgeContextOpt.get(), emitter, fullResponse, stopFlag);
            } else {
                // 如果知识库未命中，调用Gemini API进行非流式应答
                log.info("Session {}: 知识库未命中。将调用Gemini API进行非流式应答。", sessionId);

                String geminiAnswer = askGemini(userQuestion);
                fullResponse.append(geminiAnswer);

                // 一次性将Gemini的完整回答发送给前端
                ChatResponseChunkVO chunk = new ChatResponseChunkVO("CHUNK", geminiAnswer, sessionId, historyId);
                emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(chunk)));

                // 发送结束信号
                ChatResponseChunkVO doneChunk = new ChatResponseChunkVO("DONE", null, sessionId, historyId);
                emitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(doneChunk)));
            }

        } catch (Exception e) {
            log.error("在处理聊天流时发生异常: " + e.getMessage(), e);
            throw new RuntimeException(e); // 异常会由外层捕获并发送错误信息给前端
        } finally {
            // 步骤 4: 任务收尾
            if (!isEmitterCompleted(emitter)) {
                emitter.complete();
            }
            log.info("Background task for session {} finished.", sessionId);

            if (fullResponse.length() > 0) {
                String finalAnswer = fullResponse.toString();

                // ==================== [START OF FINAL FIX] ====================
                // 对从模型获取的回答进行编码净化，以防止无效的UTF-8字节导致序列化失败。
                String sanitizedAnswer = new String(finalAnswer.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
                // ===================== [END OF FINAL FIX] =====================

                // 使用净化后的字符串进行后续操作
                updateChatHistoryAsync(historyId, sanitizedAnswer);
                addAnswerToLfuCache(questionHash, sanitizedAnswer);
                log.info("Session {}: 已将问答结果存入LFU缓存, Hash: {}", sessionId, questionHash);

                // 更新Redis中的会话历史
                ChatHistory currentTurn = new ChatHistory();
                currentTurn.setPrompt(userQuestion);
                currentTurn.setResponse(sanitizedAnswer);
                String sessionKey = SESSION_HISTORY_PREFIX + sessionId;
                redisTemplate.opsForList().leftPush(sessionKey, currentTurn);
                redisTemplate.expire(sessionKey, SESSION_HISTORY_TTL, SESSION_HISTORY_TTL_UNIT);
                log.info("Session {}: 已将会话历史存入Redis，Key: {}", sessionId, sessionKey);
            } else {
                updateChatHistoryAsync(historyId, "CANCELED OR NO RESPONSE");
            }
        }
    }

    /**
     * 调用 Gemini API 并获取回答的私有方法。
     * @param userQuestion 用户的问题
     * @return 模型的回答
     * @throws ServiceException 如果调用失败
     */
    private String askGemini(String userQuestion) {
        log.info("准备调用 Gemini API, Model: {}, Question: '{}'", geminiModel, userQuestion);

        // 1. 构建请求体 (使用 Java 8 兼容的 Arrays.asList)
        Part part = new Part(userQuestion);
        Content content = new Content(Arrays.asList(part));
        GeminiRequest request = new GeminiRequest(Arrays.asList(content));

        try {
            // 2. 调用 Feign 客户端
            GeminiResponse response = geminiApiClient.generateContent(geminiModel, request, geminiApiKey);

            // 3. 安全地解析并返回结果
            Optional<String> answerOpt = response.getFirstCandidateText();

            if (answerOpt.isPresent()) {
                String answer = answerOpt.get();
                log.info("成功从 Gemini 获取回答");
                return answer;
            } else {
                log.warn("Gemini API 返回了响应，但没有有效的文本内容。 Response: {}", response);
                throw new ServiceException("模型未能生成有效回答");
            }
        } catch (Exception e) {
            log.error("调用 Gemini API 时发生错误", e);
            throw new ServiceException("调用外部大模型服务失败");
        }
    }

    /**
     * 将原有的Ollama流式调用逻辑封装成一个方法，方便复用。
     */
    private void callOllamaStream(Long userId, String sessionId, Long historyId, String userQuestion, String knowledgeContext, SseEmitter emitter, StringBuilder fullResponse, AtomicBoolean stopFlag) throws IOException {
        // 加载历史记录
        String sessionKey = SESSION_HISTORY_PREFIX + sessionId;
        List<Object> historyObjects = redisTemplate.opsForList().range(sessionKey, 0, maxHistoryMessages - 1);
        List<ChatHistory> histories;

        if (!CollectionUtils.isEmpty(historyObjects)) {
            histories = historyObjects.stream()
                    .map(obj -> objectMapper.convertValue(obj, ChatHistory.class))
                    .collect(Collectors.toList());
        } else {
            histories = chatHistoryMapper.selectList(new LambdaQueryWrapper<ChatHistory>()
                    .eq(ChatHistory::getUserId, userId)
                    .eq(ChatHistory::getSessionId, sessionId)
                    .ne(ChatHistory::getId, historyId)
                    .ne(ChatHistory::getResponse, "PENDING")
                    .orderByDesc(ChatHistory::getCreateTime)
                    .last("LIMIT " + maxHistoryMessages));
        }

        // 构建Prompt
        final List<OllamaChatRequest.Message> messages = promptEngine.buildChatMessagesWithKnowledge(histories, knowledgeContext, userQuestion);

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
            // 如果转换失败，说明缓存数据已损坏，删除它
            redisTemplate.delete(dataKey);
            redisTemplate.opsForZSet().remove(QA_FREQUENCY_ZSET_KEY, questionHash);
            return null;
        }


        llmExecutor.execute(() -> {
            try {
                redisTemplate.opsForZSet().incrementScore(QA_FREQUENCY_ZSET_KEY, questionHash, 1.0);
                log.debug("LFU-Cache-Hit: Incremented score for hash: {}", questionHash);
            } catch (Exception e) {
                log.error("Failed to increment LFU score for hash: {}", questionHash, e);
            }
        });

        return answer;
    }

    private void addAnswerToLfuCache(String questionHash, String answer) {
        // 这个 Lua 脚本是基于我们已经确认 value 是 JSON 字符串的前提下编写的
        String luaScript =
                "-- KEYS[1]: 频率ZSET的key\n" +
                        "-- ARGV[1]: 答案 (JSON), ARGV[2]: hash (JSON), ARGV[3]: max-size (JSON)\n" +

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

                        // 使用解码后的 hash_val 拼接 key，使用原始的 ARGV[1] (带引号的JSON) 作为 value
                        "redis.call('SET', 'qa:data:' .. hash_val, ARGV[1])\n" +
                        // ZADD 时，member 必须使用被序列化过的 ARGV[2]，以保持 ZRANGE 出来时的一致性
                        "redis.call('ZADD', KEYS[1], 1, ARGV[2])\n" +
                        "return 1";

        try {
            // Java 端的准备工作保持不变
            final long SAFE_DEFAULT_MAX_SIZE = 10000L;
            long effectiveMaxSize = this.lfuCacheMaxSize > 0 ? this.lfuCacheMaxSize : SAFE_DEFAULT_MAX_SIZE;
            String maxsizeStr = String.valueOf(effectiveMaxSize);

            if (this.lfuCacheMaxSize <= 0) {
                log.warn("Configuration 'llm.cache.lfu.max-size' is not a valid positive number (was {}), " +
                        "falling back to safe default: {}.", this.lfuCacheMaxSize, SAFE_DEFAULT_MAX_SIZE);
            }

            // Java 端调用代码也保持不变，因为序列化是自动的
            redisTemplate.execute(
                    new DefaultRedisScript<>(luaScript, Long.class),
                    Arrays.asList(QA_FREQUENCY_ZSET_KEY), // KEYS 只需要 ZSET 的 key
                    answer, questionHash, maxsizeStr      // ARGS 保持不变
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