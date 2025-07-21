package studio.jiangnan.knowledge.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class KnowledgeFileMessage implements Serializable {
    private byte[] fileContent; // 文件内容
    private String originalFilename; // 原始文件名
    private String taskId; // 任务ID，用于追踪
}