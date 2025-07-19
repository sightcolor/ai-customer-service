package studio.jiangnan.system.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import studio.jiangnan.common.context.UserContext;
import studio.jiangnan.system.domain.User;
import studio.jiangnan.system.dto.ChatRequestDTO;
import studio.jiangnan.system.service.IChatService;
import studio.jiangnan.system.service.IUserService;

import javax.validation.Valid;

/**
 * 聊天核心接口
 * 处理已认证用户的核心聊天请求，与前端交互最频繁的接口。
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    @Autowired
    private IChatService chatService;

    @Autowired
    private IUserService userService;

    /**
     * 发起流式聊天
     *
     * @param chatRequestDTO 聊天请求体
     * @return SseEmitter，用于流式响应
     */
    @PostMapping("/completions")
    public SseEmitter streamChat(@Valid @RequestBody ChatRequestDTO chatRequestDTO) {
        // SSE连接默认超时时间1小时，可以根据需要调整
        SseEmitter sseEmitter = new SseEmitter(3600_000L);

        // 获取当前用户ID (此接口需要JWT认证)
        Long userId = userService.getCurrentUserId();

        // 委托给Service层处理业务逻辑和SSE推送
        chatService.streamCompletion(chatRequestDTO, userId, sseEmitter);

        return sseEmitter;
    }
}