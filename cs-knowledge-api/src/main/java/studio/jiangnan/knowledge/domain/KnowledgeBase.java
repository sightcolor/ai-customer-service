package studio.jiangnan.knowledge.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 知识库数据库实体类 (PO - Persistent Object)
 * 映射数据库中的 `knowledge_base` 表。
 */
@Data
@TableName("knowledge_base")
public class KnowledgeBase {

    /**
     * 唯一主键，设置为自增
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 标准问题或摘要
     */
    private String question;

    /**
     * 标准答案
     */
    private String answer;

    /**
     * 用于匹配的关键词，以逗号分隔
     */
    private String keywords;

    /**
     * 内容哈希值(SHA-256)，用于去重。
     * 这是确保知识唯一性的关键字段。
     */
    private String documentHash;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}