package studio.jiangnan.system.vo.history;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class HistorySessionVO {

    private String sessionId;
    private String title;

    private LocalDateTime lastUpdateTime;

}