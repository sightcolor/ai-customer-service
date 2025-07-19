package studio.jiangnan.system.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 聊天流式响应数据块视图对象
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatResponseChunkVO {
    private String type; // 数据块类型：CHUNK表示内容片段，DONE表示结束 "CHUNK" or "DONE"
    private String content; // 内容片段或最终内容  null for DONE type
    private String sessionId; // 当前会话ID
    private Long historyId; // 本次对话在数据库中的历史记录ID，在第一个CHUNK中返回
}