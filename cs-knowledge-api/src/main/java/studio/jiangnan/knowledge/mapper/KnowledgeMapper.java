package studio.jiangnan.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param; // 引入Param注解
import studio.jiangnan.knowledge.domain.KnowledgeBase;



/**
 * 知识库表的数据访问接口
 */
@Mapper
public interface KnowledgeMapper extends BaseMapper<KnowledgeBase> {

    /**
     * 根据文档内容的哈希值查询记录数。
     * SQL语句定义在对应的XML映射文件中。
     *
     * @param hash 计算出的文档哈希值
     * @return 数据库中具有相同哈希值的记录数量
     */
    int countByDocumentHash(@Param("hash") String hash); // 使用@Param注解，确保XML能正确识别参数名

    /**
     * 分页并根据关键词查询知识库列表
     * 这个方法将与XML中的动态SQL绑定，实现灵活的分页和模糊查询。
     *
     * @param page    MyBatis-Plus提供的分页对象，包含了pageNum和pageSize信息
     * @param keyword 搜索关键词(可选)
     * @return 一个包含了分页结果和总数的分页对象
     */
    IPage<KnowledgeBase> selectKnowledgePage(Page<?> page, @Param("keyword") String keyword);

}