// cs-chat-service/src/main/java/studio/jiangnan/chat/controller/ChatController.java
package studio.jiangnan.chat.controller;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import studio.jiangnan.chat.dto.ChatRequestDTO;
import studio.jiangnan.chat.service.IChatService;
import studio.jiangnan.common.core.R;

import javax.validation.Valid;

/**
 * 聊天核心接口 (微服务改造后)
 */
@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final IChatService chatService;
    // 移除了对 IUserService 的依赖

    /**
     * 发起流式聊天
     *
     * @param userId         从网关传递过来的用户ID
     * @param chatRequestDTO 聊天请求体
     * @return SseEmitter，用于流式响应
     */
    @PostMapping("/completions")
    public SseEmitter streamChat(
            @RequestHeader("X-User-Id") Long userId, // <--- 核心改动：从请求头获取用户ID
            @Valid @RequestBody ChatRequestDTO chatRequestDTO
    ) {
        log.info("用户 {} 正在发起流式聊天请求，会话ID: {}", userId, chatRequestDTO.getSessionId());

        // 直接调用Service层的方法，并将 userId 传递下去
        return chatService.startStreamingChat(chatRequestDTO, userId);
    }

    /**
     * 停止流式生成
     *
     * @param sessionId 目标会话ID
     * @return 通用成功响应
     */
    @PostMapping("/completions/{sessionId}/stop")
    public R<Void> stopStream(@PathVariable("sessionId") String sessionId) {
        // 这个接口通常不需要用户信息，所以保持不变
        chatService.stopStream(sessionId);
        return R.success("成功发送停止信号");
    }
}