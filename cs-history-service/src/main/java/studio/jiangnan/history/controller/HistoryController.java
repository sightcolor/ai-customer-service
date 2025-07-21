package studio.jiangnan.history.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
// 移除了对 IUserService 的导入
import studio.jiangnan.common.core.PageVO;
import studio.jiangnan.common.core.R;

import studio.jiangnan.history.service.IHistoryService;
import studio.jiangnan.history.vo.HistoryMessageVO;
import studio.jiangnan.history.vo.HistorySessionVO;

import java.util.List;

/**
 * 历史记录模块 - Controller (微服务改造后)
 */
@RestController
@RequestMapping("/api/history")
public class HistoryController {

    private final IHistoryService historyService;
    // 不再需要 UserClient，因为所有方法都直接从请求头获取 userId

    @Autowired
    public HistoryController(IHistoryService historyService) {
        this.historyService = historyService;
    }

    /**
     * 4.1 按会话分组查询
     *
     * @param userId   从网关传递过来的用户ID
     * @param pageNum  页码
     * @param pageSize 每页数量
     * @return 分页的会话列表
     */
    @GetMapping("/sessions")
    public R<PageVO<HistorySessionVO>> getSessions(
            @RequestHeader("X-User-Id") Long userId, // <--- 关键改动：从请求头获取用户ID
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize
    ) {
        // userId 已通过参数传入，直接使用
        PageVO<HistorySessionVO> pageVO = historyService.listSessionsByPage(userId, pageNum, pageSize);
        return R.success(pageVO);
    }

    /**
     * 4.2 查询指定会话的完整记录
     *
     * @param userId    从网关传递过来的用户ID
     * @param sessionId 从路径中获取的会话ID
     * @return 该会话下的所有问答记录
     */
    @GetMapping("/sessions/{sessionId}")
    public R<List<HistoryMessageVO>> getMessages(
            @RequestHeader("X-User-Id") Long userId, // <--- 关键改动：从请求头获取用户ID
            @PathVariable String sessionId
    ) {
        // userId 已通过参数传入，直接使用
        List<HistoryMessageVO> messages = historyService.listMessagesBySessionId(userId, sessionId);
        return R.success(messages);
    }

    /**
     * 4.3 删除单条历史记录
     *
     * @param userId    从网关传递过来的用户ID
     * @param historyId 要删除的记录ID
     * @return 成功时返回 204 No Content
     */
    @DeleteMapping("/{historyId}")
    public ResponseEntity<Void> deleteMessage(
            @RequestHeader("X-User-Id") Long userId, // <--- 关键改动：从请求头获取用户ID
            @PathVariable Long historyId
    ) {
        // userId 已通过参数传入，直接使用
        historyService.deleteHistoryMessage(userId, historyId);
        return new ResponseEntity<>(HttpStatus.NO_CONTENT);
    }

    /**
     * 4.4 删除整个会话
     *
     * @param userId    从网关传递过来的用户ID
     * @param sessionId 要删除的会话ID
     * @return 成功时返回 204 No Content
     */
    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(
            @RequestHeader("X-User-Id") Long userId, // <--- 关键改动：从请求头获取用户ID
            @PathVariable String sessionId
    ) {
        // userId 已通过参数传入，直接使用
        historyService.deleteSession(userId, sessionId);
        return new ResponseEntity<>(HttpStatus.NO_CONTENT);
    }
}