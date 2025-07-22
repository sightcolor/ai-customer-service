package studio.jiangnan.system.client.gemini;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
// NON_NULL 可以在序列化为 JSON 时忽略 null 值的字段，让请求体更干净
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Content {

    /**
     * 新增字段：消息的角色 ("user" 或 "model")
     */
    private String role;

    private List<Part> parts;

    /**
     * 为了兼容旧代码可能存在的调用方式，保留一个只含 parts 的构造函数
     * @param parts 消息内容部分
     */
    public Content(List<Part> parts) {
        this.parts = parts;
    }
}