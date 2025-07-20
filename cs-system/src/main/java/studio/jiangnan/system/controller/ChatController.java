package studio.jiangnan.system.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import studio.jiangnan.common.core.R; // 导入统一响应对象
import studio.jiangnan.system.dto.ChatRequestDTO;
import studio.jiangnan.system.service.IChatService;
import studio.jiangnan.system.service.IUserService; // 保留 IUserService 的导入

import javax.validation.Valid;

/**
 * 聊天核心接口
 * 处理已认证用户的核心聊天请求，与前端交互最频繁的接口。
 */
@RestController
@RequestMapping("/api")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final IChatService chatService;
    private final IUserService userService;

    @Autowired
    public ChatController(IChatService chatService, IUserService userService) {
        this.chatService = chatService;
        this.userService = userService;
    }

    /**
     * 发起流式聊天
     *
     * @param chatRequestDTO 聊天请求体
     * @return SseEmitter，用于流式响应
     */
    @PostMapping("/chat/completions")
    public SseEmitter streamChat(@Valid @RequestBody ChatRequestDTO chatRequestDTO) {
        // 1. 获取当前用户ID (按照您的要求，保留原有逻辑)
        Long userId = userService.getCurrentUserId();

        log.info("用户 {} 正在发起流式聊天请求，会话ID: {}", userId, chatRequestDTO.getSessionId());

        // 2. 直接调用Service层的方法，并返回它创建的SseEmitter
        return chatService.startStreamingChat(chatRequestDTO, userId);
    }

    /**
     * 停止流式生成
     *
     * @param sessionId 目标会话ID
     * @return 通用成功响应
     */
    @PostMapping("/chat/completions/{sessionId}/stop")
    public R<Void> stopStream(@PathVariable("sessionId") String sessionId) {
        // 调用业务层逻辑
        chatService.stopStream(sessionId);
        
        // 200 OK: 成功发送停止信号
        return R.success("成功发送停止信号");
    }
}