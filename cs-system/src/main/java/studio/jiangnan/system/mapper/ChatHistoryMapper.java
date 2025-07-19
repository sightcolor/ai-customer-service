package studio.jiangnan.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import studio.jiangnan.system.domain.ChatHistory;

/**
 * 聊天历史记录Mapper
 */
@Mapper
public interface ChatHistoryMapper extends BaseMapper<ChatHistory> {
    // MyBatis-Plus 提供了基础的CRUD方法
}