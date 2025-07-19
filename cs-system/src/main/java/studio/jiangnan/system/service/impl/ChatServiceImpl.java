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
import studio.jiangnan.system.mapper.ChatHistoryMapper;
import studio.jiangnan.system.service.IChatService;
import studio.jiangnan.system.vo.ChatResponseChunkVO;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 聊天核心业务实现
 * 编排整个问答流程，处理流式数据推送。
 */
@Service
public class ChatServiceImpl implements IChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);

    @Autowired
    private OllamaClient ollamaClient;

    @Autowired
    private PromptEngine promptEngine;

    @Autowired
    private ChatHistoryMapper chatHistoryMapper;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${llm.model:deepseek-coder:1.3b}") // 配置LLM模型名称
    private String llmModel;

    @Value("${llm.max-history-messages:5}") // 注入maxHistoryMessages
    private int maxHistoryMessages;

    @Override
    public void streamCompletion(ChatRequestDTO chatRequestDTO, Long userId, SseEmitter sseEmitter) {
        String sessionId = chatRequestDTO.getSessionId();
        if (sessionId == null || sessionId.trim().isEmpty()) {
            sessionId = UUID.randomUUID().toString(); // 如果没有提供，生成新的sessionId
            log.info("用户 {} 发起新会话，生成sessionId: {}", userId, sessionId);
        } else {
            log.info("用户 {} 正在继续会话: {}", userId, sessionId);
        }

        // 1. 预先保存一个聊天历史记录的占位符，获取historyId
        ChatHistory placeholderHistory = new ChatHistory();
        placeholderHistory.setUserId(userId);
        placeholderHistory.setSessionId(sessionId);
        placeholderHistory.setPrompt(chatRequestDTO.getPrompt());
        placeholderHistory.setResponse("PENDING"); // 初始响应为占位符
        placeholderHistory.setCreateTime(LocalDateTime.now());
        placeholderHistory.setUpdateTime(LocalDateTime.now());
        chatHistoryMapper.insert(placeholderHistory);
        Long historyId = placeholderHistory.getId(); // 获取自增的ID

        StringBuilder fullResponse = new StringBuilder(); // 用于累积完整响应，稍后保存

        try {
            // 2. 获取历史消息（用于构建多轮对话上下文）
            List<ChatHistory> histories = chatHistoryMapper.selectList(new LambdaQueryWrapper<ChatHistory>()
                    .eq(ChatHistory::getUserId, userId)
                    .eq(ChatHistory::getSessionId, sessionId)
                    .ne(ChatHistory::getResponse, "PENDING") // 排除当前或未完成的占位符
                    .orderByDesc(ChatHistory::getCreateTime) // 按时间倒序
                    .last("LIMIT " + maxHistoryMessages)); // 使用maxHistoryMessages作为LIMIT参数

            // 3. 构建Ollama请求的messages
            List<OllamaChatRequest.Message> messages = promptEngine.buildChatMessages(histories, chatRequestDTO.getPrompt());

            // 4. 构建Ollama请求体
            OllamaChatRequest ollamaRequest = OllamaChatRequest.builder()
                    .model(llmModel)
                    .messages(messages)
                    .stream(true)
                    .build();

            // 5. 调用Ollama客户端发起流式请求
            List<String> streamLines = ollamaClient.streamChat(ollamaRequest);

            // 6. 逐块处理Ollama的流式响应，并通过SSE推送给前端
            for (String jsonLine : streamLines) {
                // log.debug("Received raw Ollama line: {}", jsonLine);
                if (jsonLine == null || jsonLine.trim().isEmpty()) {
                    continue;
                }

                com.fasterxml.jackson.databind.JsonNode node = objectMapper.readTree(jsonLine);
                 // log.debug("Parsed Ollama JSON node: {}", node.toString());
                String content = "";
                boolean done = false;

                // Ollama 响应解析逻辑
                // 尝试从 "message" -> "content" 中获取
                if (node.has("message") && node.get("message").has("content")) {
                    content = node.get("message").get("content").asText();
                }
                // 兼容直接的 "response" 字段，可能存在于旧版或不同类型的流
                else if (node.has("response")) {
                    content = node.get("response").asText();
                }

                // 获取 "done" 标志
                if (node.has("done")) {
                    done = node.get("done").asBoolean();
                }

                if (content != null && !content.isEmpty()) {
                    fullResponse.append(content); // 累积完整响应
                    ChatResponseChunkVO chunk = new ChatResponseChunkVO("CHUNK", content, sessionId, historyId);
                    sseEmitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(chunk)));
                }

                if (done) {
                    break; // 结束流
                }
            }

            // 7. 发送DONE消息，通知前端流结束
            ChatResponseChunkVO doneChunk = new ChatResponseChunkVO("DONE", null, sessionId, historyId);
            sseEmitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(doneChunk)));

        } catch (ServiceException e) {
            // 捕获LLM服务相关的业务异常，直接发送错误到前端并关闭连接
            log.error("LLM服务异常: {}", e.getMessage(), e);
            try {
                // 发送ERROR类型的chunk给前端
                sseEmitter.send(SseEmitter.event().data(objectMapper.writeValueAsString(new ChatResponseChunkVO("ERROR", e.getMessage(), sessionId, historyId))));
            } catch (IOException ioException) {
                log.error("发送SSE错误消息失败: {}", ioException.getMessage());
            } finally {
                // 确保SSE连接最终关闭，无论成功或失败
                sseEmitter.completeWithError(e);
            }
            return;
        } catch (IOException e) {
            log.error("SSE发送或JSON处理失败: {}", e.getMessage(), e);
            sseEmitter.completeWithError(e);
            return;
        } catch (Exception e) {
            log.error("聊天流处理发生未知错误: {}", e.getMessage(), e);
            sseEmitter.completeWithError(e);
            return;
        } finally {
            // 确保SSE连接最终关闭
            sseEmitter.complete();
        }

        // 8. 异步保存完整聊天记录（更新占位符）
        updateChatHistoryAsync(historyId, fullResponse.toString());
    }

    /**
     * 异步更新聊天历史记录
     * @param historyId   历史记录ID
     * @param fullResponse 完整的模型响应
     */
    @Async // 需要在启动类或配置类上开启 @EnableAsync
    public void updateChatHistoryAsync(Long historyId, String fullResponse) {
        try {
            ChatHistory chatHistory = chatHistoryMapper.selectById(historyId);
            if (chatHistory != null) {
                chatHistory.setResponse(fullResponse);
                chatHistory.setUpdateTime(LocalDateTime.now());
                chatHistoryMapper.updateById(chatHistory);
                log.info("聊天历史记录 {} 更新完成。", historyId);
            }
        } catch (Exception e) {
            log.error("异步更新聊天历史记录 {} 失败: {}", historyId, e.getMessage(), e);
            // 考虑重试机制或发送失败通知
        }
    }
}