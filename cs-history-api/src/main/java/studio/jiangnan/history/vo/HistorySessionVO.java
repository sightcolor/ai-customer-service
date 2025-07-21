package studio.jiangnan.history.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class HistorySessionVO {

    private String sessionId;
    private String title;

    private LocalDateTime lastUpdateTime;

}