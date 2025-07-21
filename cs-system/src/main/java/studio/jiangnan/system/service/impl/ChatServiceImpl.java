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
 */
@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements IChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);

    private final RedisTemplate<String, Object> redisTemplate;
    private final IKnowledgeService knowledgeService;
    private final OllamaClient ollamaClient;
    private final PromptEngine promptEngine;
    private final ChatHistoryMapper chatHistoryMapper;
    private final ObjectMapper objectMapper;
    private final SseSessionManager sseSessionManager;

    private final ExecutorService llmExecutor = Executors.newCachedThreadPool(
            r -> new Thread(r, "llm-stream-pool-" + r.hashCode()));

    @Value("${llm.model}")
    private String llmModel;
    @Value("${llm.max-history-messages}")
    private int maxHistoryMessages;
    @Value("${llm.cache.lfu.max-size:10000}")
    private long lfuCacheMaxSize;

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

        // ============================ 调试日志 START ============================
        log.info(""); // 打印一个空行，方便区分每次请求的日志
        log.info(">>>>>>>>>>>>>>>>>> [DEBUG-CHECK-START] <<<<<<<<<<<<<<<<<<");
        log.info("[DEBUG-CHECK-1] Starting processing for question: '{}', Length: {}", userQuestion, userQuestion.length());
        String debugHash = Hashing.sha256().hashString(userQuestion, StandardCharsets.UTF_8).toString();
        String debugKey = QA_CACHE_DATA_PREFIX + debugHash;
        log.info("[DEBUG-CHECK-1.5] Calculated hash: {}, Full cache key: {}", debugHash, debugKey);

        try {
            Object valueBefore = redisTemplate.opsForValue().get(debugKey);
            log.info("[DEBUG-CHECK-2] Before processing, cache value for this key is: {}", valueBefore);
        } catch (Exception e) {
            log.error("[DEBUG-CHECK-ERROR] Error checking cache manually before processing", e);
        }
        // ============================ 调试日志 END ============================

        String questionHash = debugHash;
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
                log.info(">>>>>>>>>>>>>>>>>> [DEBUG-CHECK-END] (Cache Hit) <<<<<<<<<<<<<<<<<<");
                log.info("");
            }
            return;
        }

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
            String sessionKey = SESSION_HISTORY_PREFIX + sessionId;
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

            final List<OllamaChatRequest.Message> messages;
            Optional<String> knowledgeContextOpt = knowledgeService.search(userQuestion);

            if (knowledgeContextOpt.isPresent()) {
                log.info("Session {}: 知识库命中！将使用增强型Prompt。", sessionId);
                messages = promptEngine.buildChatMessagesWithKnowledge(histories, knowledgeContextOpt.get(), userQuestion);
            } else {
                log.info("Session {}: 知识库未命中。使用标准对话模式。", sessionId);
                messages = promptEngine.buildChatMessages(histories, userQuestion);
            }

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
                updateChatHistoryAsync(historyId, finalAnswer);
                addAnswerToLfuCache(questionHash, finalAnswer);
                log.info("Session {}: 已将问答结果存入LFU缓存, Hash: {}", sessionId, questionHash);

                // ============================ 调试日志 START ============================
                try {
                    Object valueAfter = redisTemplate.opsForValue().get(debugKey);
                    log.info("[DEBUG-CHECK-3] After addAnswerToLfuCache, re-checking the value. Cache is now: {}", valueAfter != null ? "FOUND" : "!!! NOT FOUND !!!");
                } catch (Exception e) {
                    log.error("[DEBUG-CHECK-ERROR] Error checking cache after write", e);
                }
                // ============================ 调试日志 END ============================

                ChatHistory currentTurn = new ChatHistory();
                currentTurn.setPrompt(userQuestion);
                currentTurn.setResponse(finalAnswer);
                String sessionKey = SESSION_HISTORY_PREFIX + sessionId;
                redisTemplate.opsForList().leftPush(sessionKey, currentTurn);
                redisTemplate.expire(sessionKey, SESSION_HISTORY_TTL, SESSION_HISTORY_TTL_UNIT);
                log.info("Session {}: 已将会话历史存入Redis，Key: {}", sessionId, sessionKey);
            } else {
                updateChatHistoryAsync(historyId, "CANCELED OR NO RESPONSE");
            }
            log.info(">>>>>>>>>>>>>>>>>> [DEBUG-CHECK-END] (Cache Miss) <<<<<<<<<<<<<<<<<<");
            log.info("");
        }
    }

    private String checkAndIncrementLfuCache(String questionHash) {
        String dataKey = QA_CACHE_DATA_PREFIX + questionHash;
        Object rawValue = redisTemplate.opsForValue().get(dataKey);

        if (rawValue == null) {
            return null;
        }

        String answer;
        // 因为使用Jackson序列化，String会被存为带引号的JSON字符串，比如 "some answer"
        // 需要正确地把它转换回来
        if (rawValue instanceof String) {
            answer = (String) rawValue;
        } else {
            // 如果不是String，尝试用ObjectMapper转换，这可能更通用
            answer = objectMapper.convertValue(rawValue, String.class);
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

    // 在 ChatServiceImpl.java 中
    private void addAnswerToLfuCache(String questionHash, String answer) {
        // 这个脚本将淘汰逻辑和写入逻辑结合，并采用最安全的方式处理参数。
        String luaScript =
                "-- KEYS[1]: 频率ZSET的key, KEYS[2]: 数据String的key\n" +
                        "-- ARGV[1]: 答案, ARGV[2]: 频率ZSET的member(hash), ARGV[3]: 缓存最大容量(字符串)\n" +

                        "local maxSize = tonumber(ARGV[3])\n" +
                        "local currentSize = redis.call('ZCARD', KEYS[1])\n" +

                        // 淘汰逻辑
                        "if currentSize >= maxSize then\n" +
                        "    local victims = redis.call('ZRANGE', KEYS[1], 0, 0)\n" +
                        "    if victims and #victims > 0 then\n" +
                        "        local victimHash = victims[1]\n" +
                        "        redis.call('ZREM', KEYS[1], victimHash)\n" +
                        "        redis.call('DEL', 'qa:data:' .. victimHash)\n" + // 注意：这里硬编码了前缀
                        "    end\n" +
                        "end\n" +

                        // 写入逻辑
                        "redis.call('SET', KEYS[2], ARGV[1])\n" +
                        "redis.call('ZADD', KEYS[1], 1, ARGV[2])\n" +
                        "return 1";

        try {
            String dataKey = QA_CACHE_DATA_PREFIX + questionHash;

            // 我们在Java端把maxSize转成字符串，确保传递给Lua的是纯数字字符串
            String maxsizeStr = String.valueOf(lfuCacheMaxSize);

            redisTemplate.execute(
                    new DefaultRedisScript<>(luaScript, Long.class),
                    Arrays.asList(QA_FREQUENCY_ZSET_KEY, dataKey), // KEYS: 1. ZSET名, 2. 完整的数据key
                    answer, questionHash, maxsizeStr               // ARGV: 1. 答案, 2. hash, 3. maxsize字符串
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