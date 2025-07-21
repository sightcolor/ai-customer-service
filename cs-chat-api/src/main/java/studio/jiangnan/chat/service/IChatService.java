package studio.jiangnan.chat.service;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import studio.jiangnan.chat.dto.ChatRequestDTO;

/**
 * 聊天业务接口
 */
public interface IChatService {

    /**
     * 开始一个流式对话。
     *
     * @param chatRequestDTO 聊天请求数据
     * @param userId         当前用户ID
     * @return SseEmitter 实例，用于向客户端推送流式数据
     */
    SseEmitter startStreamingChat(@javax.validation.Valid ChatRequestDTO chatRequestDTO, Long userId);

    /**
     * 主动停止一个正在进行的流式回答。
     *
     * @param sessionId 目标会话ID
     * @throws studio.jiangnan.common.exception.ServiceException 如果会话ID不存在或已结束
     */
    void stopStream(String sessionId);
}