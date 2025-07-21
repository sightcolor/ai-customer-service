// 文件路径: src/main/java/studio/jiangnan/system/client/gemini/GeminiResponse.java
package studio.jiangnan.system.client.gemini;

import lombok.Data;
import java.util.List;
import java.util.Optional;

@Data
public class GeminiResponse {
    private List<Candidate> candidates;

    /**
     * 辅助方法，安全地获取第一个候选者的文本内容。
     * @return 如果存在，则返回文本内容；否则返回空 Optional。
     */
    public Optional<String> getFirstCandidateText() {
        return Optional.ofNullable(candidates)
                .filter(c -> !c.isEmpty())
                .map(c -> c.get(0))
                .map(Candidate::getContent)
                .map(Content::getParts)
                .filter(p -> !p.isEmpty())
                .map(p -> p.get(0))
                .map(Part::getText);
    }
}