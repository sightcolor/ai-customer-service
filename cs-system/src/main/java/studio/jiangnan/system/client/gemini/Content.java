// 文件路径: src/main/java/studio/jiangnan/system/client/gemini/Content.java
package studio.jiangnan.system.client.gemini;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Content {
    private List<Part> parts;
}