package studio.jiangnan.system.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import studio.jiangnan.system.domain.ChatHistory;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Prompt构造器。
 * 负责将用户的当前问题、历史对话组合成一个高质量的Prompt，再交给LLM。
 */
@Component
public class PromptEngine {

    @Value("${llm.max-history-messages:5}") // 从配置中读取最大历史消息数
    private int maxHistoryMessages;

    // extend：可以在这里注入知识库服务，获取相关信息并添加到system prompt

    /**
     * 构建用于Ollama聊天的消息列表
     *
     * @param chatHistories   当前会话的历史聊天记录
     * @param currentPrompt 用户当前的提问
     * @return 适合Ollama请求的messages列表
     */
    public List<OllamaChatRequest.Message> buildChatMessages(List<ChatHistory> chatHistories, String currentPrompt) {
        List<OllamaChatRequest.Message> messages = new ArrayList<>();

        // 1. 添加系统角色消息 (可选，可从配置或知识库中获取)
        // messages.add(OllamaChatRequest.Message.builder().role("system").content("你是一个友好的AI助手。").build());

        // 2. 添加历史消息（通常是最近的N条）
        if (chatHistories != null && !chatHistories.isEmpty()) {
            // 只取最近的N条历史记录，避免过长
            List<ChatHistory> recentHistories = chatHistories.stream()
                    .sorted((h1, h2) -> h2.getCreateTime().compareTo(h1.getCreateTime())) // 按时间倒序
                    .limit(maxHistoryMessages) // 取最近N条
                    .collect(Collectors.toList());

            // 倒序添加，确保最早的在前面
            for (int i = recentHistories.size() - 1; i >= 0; i--) { // 正序遍历限额后的历史记录
                ChatHistory history = recentHistories.get(i);
                messages.add(OllamaChatRequest.Message.builder().role("user").content(history.getPrompt()).build());
                messages.add(OllamaChatRequest.Message.builder().role("assistant").content(history.getResponse()).build());
            }
        }

        // 3. 添加用户当前问题
        messages.add(OllamaChatRequest.Message.builder().role("user").content(currentPrompt).build());

        return messages;
    }
}