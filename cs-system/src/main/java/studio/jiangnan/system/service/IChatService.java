package studio.jiangnan.system.service;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import studio.jiangnan.system.dto.ChatRequestDTO;

/**
 * 聊天业务接口
 *
 * @author 您的名字
 */
public interface IChatService {

    /**
     * 发起流式聊天，以SSE推送回答
     *
     * @param chatRequestDTO 聊天请求数据
     * @param userId         当前用户ID
     * @param sseEmitter     SSE连接发射器
     */
    void streamCompletion(ChatRequestDTO chatRequestDTO, Long userId, SseEmitter sseEmitter);
}