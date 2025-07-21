// cs-knowledge-service/src/main/java/studio/jiangnan/knowledge/controller/InternalKnowledgeController.java
package studio.jiangnan.knowledge.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import studio.jiangnan.common.core.R;
import studio.jiangnan.knowledge.service.IKnowledgeService;

import java.util.Optional;

/**
 * 内部服务调用的知识库接口
 * 主要提供给问答服务进行向量搜索。
 */
@RestController
@RequestMapping("/internal/knowledge")
@RequiredArgsConstructor
public class InternalKnowledgeController {

    private final IKnowledgeService knowledgeService;

    /**
     * 实现 KnowledgeClient 中的 search 方法
     * @param query 用户的查询语句
     * @return 匹配到的最相关的知识库文本片段
     */
    @GetMapping("/search")
    public R<String> search(@RequestParam("query") String query) {
        // 调用 Service 层的核心搜索逻辑
        Optional<String> searchResult = knowledgeService.search(query);

        // 如果 Optional 中有值，就返回它；否则返回 null。
        // R.success(data) 会处理 data 为 null 的情况。
        return R.success(searchResult.orElse(null));
    }
}