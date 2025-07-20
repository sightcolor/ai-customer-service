package studio.jiangnan.system.client;

import org.springframework.stereotype.Component;
import studio.jiangnan.system.domain.ChatHistory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Component
public class PromptEngine {

    /**
     * 标准对话模式
     */
    public List<OllamaChatRequest.Message> buildChatMessages(List<ChatHistory> histories, String currentPrompt) {
        List<OllamaChatRequest.Message> messages = new ArrayList<>();
        Collections.reverse(histories);
        for (ChatHistory history : histories) {
            messages.add(new OllamaChatRequest.Message("user", history.getPrompt()));
            messages.add(new OllamaChatRequest.Message("assistant", history.getResponse()));
        }
        messages.add(new OllamaChatRequest.Message("user", currentPrompt));
        return messages;
    }

    /**
     * 采用更符合对话模型习惯的“角色扮演”模板，引导模型进行正确的思考。
     */
    public List<OllamaChatRequest.Message> buildChatMessagesWithKnowledge(List<ChatHistory> histories, String knowledgeContext, String currentPrompt) {
        // 对于RAG任务，有时为了让模型更专注于当前知识，可以考虑暂时忽略历史对话。
        // 如果希望保留历史对话，可以取消下面这行代码的注释。
        // List<OllamaChatRequest.Message> messages = buildChatMessages(histories, ""); // 先构建历史

        List<OllamaChatRequest.Message> messages = new ArrayList<>();


        // 1. 设置系统级指令，定义角色和总体规则
        String systemInstruction = "你是一个专业、乐于助人的AI客服助理。你的任务是基于我提供的“已知信息”来回答用户的问题。请不要使用任何“已知信息”之外的知识。回答要简洁、直接、切中要点。";
        messages.add(new OllamaChatRequest.Message("system", systemInstruction));


        // 2. 将上下文和问题打包成一个清晰的用户请求
        String userRequest = String.format(
                "这是我掌握的关于这个主题的全部信息：\n\n" +
                        "--- 已知信息 ---\n" +
                        "%s\n" +
                        "--- 已知信息结束 ---\n\n" +
                        "现在，请根据这些信息，回答我下面的问题：\n" +
                        "问题：%s",
                knowledgeContext,
                currentPrompt
        );
        messages.add(new OllamaChatRequest.Message("user", userRequest));

        return messages;
    }
}