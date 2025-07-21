// 文件路径: src/main/java/studio/jiangnan/system/client/gemini/Candidate.java
package studio.jiangnan.system.client.gemini;

import lombok.Data;

@Data
public class Candidate {
    private Content content;
    // 可以添加其他字段，如 finishReason, index, etc.
}