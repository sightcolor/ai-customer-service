// cs-history-service/src/main/java/studio/jiangnan/history/controller/InternalHistoryController.java
package studio.jiangnan.history.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import studio.jiangnan.common.core.R;
import studio.jiangnan.history.domain.ChatHistory;
import studio.jiangnan.history.dto.HistoryCreateDTO;
import studio.jiangnan.history.dto.HistoryUpdateDTO;
import studio.jiangnan.history.service.IHistoryService;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 内部服务调用的历史记录接口
 * 路径以 /internal/ 开头，通常不在API网关中暴露给外部。
 */
@RestController
@RequestMapping("/internal/history")
@RequiredArgsConstructor // 使用 Lombok 自动注入 final 字段
public class InternalHistoryController {

    private final IHistoryService historyService;

    /**
     * 实现 HistoryClient 中的 createHistory 方法
     * @param dto 包含创建所需信息的DTO
     * @return 包含新创建记录ID的响应
     */
    @PostMapping
    public R<Long> createHistory(@RequestBody HistoryCreateDTO dto) {
        // 将 DTO 转换为 Domain 对象
        ChatHistory chatHistory = new ChatHistory();
        chatHistory.setUserId(dto.getUserId());
        chatHistory.setSessionId(dto.getSessionId());
        chatHistory.setPrompt(dto.getPrompt());
        chatHistory.setResponse(dto.getResponse());
        chatHistory.setCreateTime(LocalDateTime.now());
        chatHistory.setUpdateTime(LocalDateTime.now());

        // 调用 Service 层进行保存
        Long newId = historyService.createHistory(chatHistory);

        // 返回成功响应，并将新ID作为数据返回
        return R.success(newId);
    }

    /**
     * 实现 HistoryClient 中的 updateHistory 方法
     * @param id 要更新的历史记录ID
     * @param dto 包含新回答的DTO
     * @return 通用成功响应
     */
    @PutMapping("/{id}")
    public R<Void> updateHistory(@PathVariable("id") Long id, @RequestBody HistoryUpdateDTO dto) {
        historyService.updateHistoryResponse(id, dto.getResponse());
        return R.success();
    }

    /**
     * 实现 HistoryClient 中的 getRecentHistories 方法
     * @param userId 用户ID
     * @param sessionId 会话ID
     * @param limit 获取的条数
     * @return 聊天历史记录列表
     */
    @GetMapping("/recent")
    public R<List<ChatHistory>> getRecentHistories(@RequestParam("userId") Long userId,
                                                   @RequestParam("sessionId") String sessionId,
                                                   @RequestParam("limit") int limit) {
        List<ChatHistory> histories = historyService.listRecentHistories(userId, sessionId, limit);
        return R.success(histories);
    }
}