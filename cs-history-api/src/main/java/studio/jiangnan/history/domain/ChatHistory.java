package studio.jiangnan.history.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;


import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@TableName("chat_history")
public class ChatHistory implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long userId;        // 关联用户ID
    private String sessionId;   // 会话ID，用于多轮对话
    private String prompt;      // 用户的提问
    private String response;    // 模型的回答
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}