// cs-knowledge-api/src/main/java/studio/jiangnan/knowledge/client/KnowledgeClient.java
package studio.jiangnan.knowledge.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import studio.jiangnan.common.core.R;

/**
 * 知识库服务的 Feign 客户端接口
 * 供其他微服务（主要是问答服务）调用。
 */
@FeignClient(name = "cs-knowledge-service") // 这里的 name 必须与知识库服务的应用名一致
public interface KnowledgeClient {

    /**
     * 内部接口：根据查询语句在知识库中进行搜索
     *
     * @param query 用户的查询语句 (e.g., "如何报销")
     * @return 包含最相关文本片段的响应对象。如果未找到，data 字段为 null。
     */
    @GetMapping("/internal/knowledge/search")
    R<String> search(@RequestParam("query") String query);
}