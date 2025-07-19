package studio.jiangnan.system.service;

import studio.jiangnan.common.core.PageVO;
import studio.jiangnan.system.vo.history.HistorySessionVO;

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
}