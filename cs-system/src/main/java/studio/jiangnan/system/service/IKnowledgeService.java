package studio.jiangnan.system.service;

import java.util.Optional;

/**
 * 知识库核心服务接口
 * 定义了知识库的检索和管理能力，为上层业务提供统一的、稳定的调用契约。
 */
public interface IKnowledgeService {

    /**
     * 根据用户问题，在知识库中进行检索。
     *
     * @param userQuestion 用户的原始提问
     * @return 如果命中，则返回相关知识上下文（通常是标准答案）；否则返回空Optional。
     */
    Optional<String> search(String userQuestion);

    /**
     * 触发知识库的热加载或重新加载。
     * 用于在不重启服务的情况下，动态更新内存中的知识库。
     * 这是为后台管理功能预留的接口。
     */
    void reloadKnowledgeBase();
}