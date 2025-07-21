package studio.jiangnan.knowledge.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

/**
 * 创建知识条目的数据传输对象
 */
@Data
public class KnowledgeCreateDTO {

    @NotBlank(message = "问题不能为空")
    @Size(max = 500, message = "问题长度不能超过500个字符")
    private String question;

    @NotBlank(message = "答案不能为空")
    private String answer;

    // 关键词是可选的，所以不加校验注解
    private String keywords;
}