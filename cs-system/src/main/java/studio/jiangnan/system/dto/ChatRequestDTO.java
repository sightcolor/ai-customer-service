package studio.jiangnan.system.dto;

import lombok.Data;
import javax.validation.constraints.NotEmpty;

/**
 * 聊天请求数据传输对象
 */
@Data
public class ChatRequestDTO {
    @NotEmpty(message = "Prompt不能为空")
    private String prompt;

    private String sessionId; // UUID
}