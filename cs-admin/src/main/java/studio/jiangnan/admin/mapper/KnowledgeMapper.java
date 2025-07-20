package studio.jiangnan.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param; // 引入Param注解
import studio.jiangnan.admin.domain.KnowledgeBase;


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

}