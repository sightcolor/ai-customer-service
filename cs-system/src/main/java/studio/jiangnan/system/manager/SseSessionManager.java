package studio.jiangnan.system.manager;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SSE会话管理器
 * 负责追踪所有活跃的流式会话，以支持主动停止功能。
 * 这是一个单例组件，确保在整个应用中只有一个实例。
 */
@Component
public class SseSessionManager {

    private final Map<String, SseEmitter> sseEmitterMap = new ConcurrentHashMap<>();

    /**
     * 添加一个新的SSE会话。
     *
     * @param sessionId 会话ID
     * @param emitter   SseEmitter实例
     */
    public void add(String sessionId, SseEmitter emitter) {
        sseEmitterMap.put(sessionId, emitter);
    }

    /**
     * 根据会话ID移除一个SSE会话。
     * 此方法主要由 SseEmitter 的回调自动调用。
     *
     * @param sessionId 会话ID
     */
    public void remove(String sessionId) {
        sseEmitterMap.remove(sessionId);
    }

    /**
     * 根据会话ID获取一个SSE会话。
     *
     * @param sessionId 会话ID
     * @return SseEmitter实例，如果不存在则返回null
     */
    public SseEmitter get(String sessionId) {
        return sseEmitterMap.get(sessionId);
    }
}