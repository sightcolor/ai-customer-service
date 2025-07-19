package studio.jiangnan.system.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import studio.jiangnan.common.context.UserContext;
import studio.jiangnan.common.core.PageVO;
import studio.jiangnan.common.core.R;
import studio.jiangnan.system.service.IHistoryService;
import studio.jiangnan.system.service.IUserService;
import studio.jiangnan.system.vo.history.HistorySessionVO;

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
}