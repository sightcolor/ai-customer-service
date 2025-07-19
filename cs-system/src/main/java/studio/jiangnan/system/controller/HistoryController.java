package studio.jiangnan.system.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import studio.jiangnan.common.context.UserContext;
import studio.jiangnan.common.core.PageVO;
import studio.jiangnan.common.core.R;
import studio.jiangnan.system.service.IHistoryService;
import studio.jiangnan.system.service.IUserService;
import studio.jiangnan.system.vo.HistoryMessageVO;
import studio.jiangnan.system.vo.history.HistorySessionVO;

import java.util.List;

/**
 * 历史记录与反馈模块
 */
@RestController
@RequestMapping("/api/history")
public class HistoryController {

    private final IHistoryService historyService;

    private final IUserService userService;

    @Autowired
    public HistoryController(IHistoryService historyService, IUserService userService) {
        this.historyService = historyService;
        this.userService = userService;
    }

    /**
     * 4.1 按会话分组查询
     *
     * @param pageNum 页码
     * @param pageSize 每页数量
     * @return 分页的会话列表
     */
    @GetMapping("/sessions")
    public R<PageVO<HistorySessionVO>> getSessions(
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize
    ) {
        // 获取当前用户ID
        Long userId = userService.getCurrentUserId();

        // 调用Service层获取业务数据
        PageVO<HistorySessionVO> pageVO = historyService.listSessionsByPage(userId, pageNum, pageSize);

        // 返回统一的成功响应
        return R.success(pageVO);
    }
    /**
     * 4.2 查询指定会话的完整记录
     *
     * @param sessionId 从路径中获取的会话ID
     * @return 该会话下的所有问答记录
     */
    @GetMapping("sessions/{sessionId}") // 路径为 /{sessionId}，即 GET /history/sessions/{sessionId}
    public R<List<HistoryMessageVO>> getMessages(@PathVariable String sessionId) {
        // 从上下文中获取当前用户ID
        Long userId = userService.getCurrentUserId();

        // 调用Service层获取业务数据
        List<HistoryMessageVO> messages = historyService.listMessagesBySessionId(userId, sessionId);

        // 返回统一的成功响应，data部分是一个数组
        return R.success(messages);
    }

    /**
     * 4.3 删除单条历史记录
     *
     * @param historyId 要删除的记录ID
     * @return 成功时返回 204 No Content
     */
    @DeleteMapping("/{historyId}")
    public ResponseEntity<Void> deleteMessage(@PathVariable Long historyId) {
        // 从服务层中获取当前用户ID
        Long userId = userService.getCurrentUserId();

        // 调用Service层执行删除和权限校验
        // 如果有异常，会被 GlobalExceptionHandler 捕获并返回 403 或 404
        historyService.deleteHistoryMessage(userId, historyId);

        // 如果代码能执行到这里，说明删除成功，没有抛出任何异常
        // 我们返回一个 HTTP 204 No Content 响应，表示成功处理但无内容返回
        return new ResponseEntity<>(HttpStatus.NO_CONTENT);
    }

    /**
     * 4.4 删除整个会话
     *
     * @param sessionId 要删除的会话ID
     * @return 成功时返回 204 No Content
     */
    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(@PathVariable String sessionId) {
        // 从服务层中获取当前用户ID
        Long userId = userService.getCurrentUserId();

        // 调用Service层执行删除
        historyService.deleteSession(userId, sessionId);

        // 无论会话之前是否存在，操作完成后都返回 204
        return new ResponseEntity<>(HttpStatus.NO_CONTENT);
    }
}