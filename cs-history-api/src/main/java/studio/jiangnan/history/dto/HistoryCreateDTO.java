// cs-history-api/src/main/java/studio/jiangnan/history/dto/HistoryCreateDTO.java
package studio.jiangnan.history.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class HistoryCreateDTO implements Serializable {
    private static final long serialVersionUID = 1L;

    private Long userId;
    private String sessionId;
    private String prompt;
    private String response;
}