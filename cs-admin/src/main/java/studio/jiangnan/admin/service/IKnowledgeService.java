package studio.jiangnan.admin.service;

import org.springframework.web.multipart.MultipartFile;

import java.util.Optional;
import studio.jiangnan.admin.domain.KnowledgeBase;
import studio.jiangnan.admin.dto.KnowledgeCreateDTO;
import studio.jiangnan.admin.dto.KnowledgeUpdateDTO;
import studio.jiangnan.common.core.PageVO;

/**
 * 知识库核心服务接口 (数据库持久化版)
 * 定义了知识库的初始化、检索、热加载以及动态更新的统一契约。
 */
public interface IKnowledgeService {

    /**
     * 应用启动时由Spring调用的初始化方法。
     * 负责首次将数据从数据库加载到内存缓存。
     */
    void init();

    /**
     * 根据用户问题，在内存缓存中进行快速检索。
     *
     * @param question 用户的原始提问
     * @param userId 用户的原始提问
     * @return 如果命中，则返回相关知识上下文；否则返回空Optional。
     */
    Optional<String> search(String question, Long userId);


    /**
     * 触发知识库的热加载或重新加载。
     * 用于在不重启服务的情况下，动态更新内存中的知识库。
     * 通常在管理员更新了数据库内容后调用。
     */
    void reloadKnowledgeBase();

    /**
     * 处理上传的知识库文件。
     * 该方法封装了完整的业务流程：
     * 1. 解析文件。
     * 2. 对比数据库进行去重。
     * 3. 将新知识持久化到数据库。
     * 4. 自动触发内存缓存的热加载。
     *
     * @param file 用户上传的知识库文件 (通常是JSON格式)
     * @return 返回一个包含处理结果的描述信息，如 "处理完成，新增5条，忽略3条重复知识。"
     */
    String processKnowledgeFile(MultipartFile file);

    /**
     * 分页查询知识条目
     */
    PageVO<KnowledgeBase> listKnowledgeByPage(Integer pageNum, Integer pageSize, String keyword);

    /**
     * 创建一个新的知识条目
     * @param createDTO 包含新知识数据的DTO
     * @return 创建成功后，返回包含完整信息（如ID）的KnowledgeBase对象
     */
    KnowledgeBase createKnowledge(KnowledgeCreateDTO createDTO);

    /**
     *  更新一个已存在的知识条目
     * @param id 需要更新的知识条目的ID
     * @param updateDTO 包含更新数据的DTO
     * @return 更新成功后，返回包含完整信息（如ID）的KnowledgeBase对象
     */
    KnowledgeBase updateKnowledge(Long id, KnowledgeUpdateDTO updateDTO);

    /**
     * 根据ID删除一个知识条目
     * @param id 需要删除的知识条目的ID
     */
    void deleteKnowledge(Long id);

}