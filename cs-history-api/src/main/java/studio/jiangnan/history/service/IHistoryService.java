package studio.jiangnan.history.service;



import studio.jiangnan.common.core.PageVO;
import studio.jiangnan.history.domain.ChatHistory;
import studio.jiangnan.history.vo.HistoryMessageVO;
import studio.jiangnan.history.vo.HistorySessionVO;

import java.util.List;

/**
 *历史记录与反馈模块
 */
public interface IHistoryService {

    /**
     * 按会话分组分页获取历史记录
     *
     * @param userId 当前用户ID
     * @param pageNum 页码
     * @param pageSize 每页数量
     * @return 封装好的分页视图对象
     */
    PageVO<HistorySessionVO> listSessionsByPage(Long userId, int pageNum, int pageSize);

    /**
     * 获取指定会话的所有问答记录
     *
     * @param userId    当前用户ID，用于权限校验
     * @param sessionId 目标会话ID
     * @return 该会话下的消息列表
     */
    List<HistoryMessageVO> listMessagesBySessionId(Long userId, String sessionId);

    /**
     * 删除一条指定的问答记录
     *
     * @param userId    当前用户ID，用于权限校验
     * @param historyId 要删除的记录ID
     */
    void deleteHistoryMessage(Long userId, Long historyId);

    /**
     * 删除一个完整对话会话的所有记录
     *
     * @param userId    当前用户ID
     * @param sessionId 要删除的会话ID
     */
    void deleteSession(Long userId, String sessionId);

    List<ChatHistory> listRecentHistories(Long userId, String sessionId, int limit);

    Long createHistory(ChatHistory chatHistory);

    void updateHistoryResponse(Long id, String response);
}