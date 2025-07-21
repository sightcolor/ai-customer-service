// cs-history-api/src/main/java/studio/jiangnan/history/dto/HistoryUpdateDTO.java
package studio.jiangnan.history.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class HistoryUpdateDTO implements Serializable {
    private static final long serialVersionUID = 1L;

    private String response;
}