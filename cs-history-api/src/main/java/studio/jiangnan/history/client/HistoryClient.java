// cs-history-api/src/main/java/studio/jiangnan/history/client/HistoryClient.java
package studio.jiangnan.history.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
import studio.jiangnan.common.core.R;
import studio.jiangnan.history.domain.ChatHistory;
import studio.jiangnan.history.dto.HistoryCreateDTO;
import studio.jiangnan.history.dto.HistoryUpdateDTO;

import java.util.List;

/**
 * 历史服务的 Feign 客户端接口
 * 其他服务通过这个接口来远程调用历史服务的功能。
 */
@FeignClient(name = "cs-history-service") // name 必须是历史服务的应用名
public interface HistoryClient {

    /**
     * 内部接口：创建一条新的历史记录
     * @param dto 包含创建所需信息的DTO
     * @return 包含新创建记录ID的响应
     */
    @PostMapping("/internal/history")
    R<Long> createHistory(@RequestBody HistoryCreateDTO dto);

    /**
     * 内部接口：根据ID更新历史记录的回答
     * @param id 要更新的历史记录ID
     * @param dto 包含新回答的DTO
     * @return 通用成功响应
     */
    @PutMapping("/internal/history/{id}")
    R<Void> updateHistory(@PathVariable("id") Long id, @RequestBody HistoryUpdateDTO dto);

    /**
     * 内部接口：获取指定用户的近期会话历史
     * @param userId 用户ID
     * @param sessionId 会话ID
     * @param limit 获取的条数
     * @return 聊天历史记录列表
     */
    @GetMapping("/internal/history/recent")
    R<List<ChatHistory>> getRecentHistories(@RequestParam("userId") Long userId,
                                            @RequestParam("sessionId") String sessionId,
                                            @RequestParam("limit") int limit);
}