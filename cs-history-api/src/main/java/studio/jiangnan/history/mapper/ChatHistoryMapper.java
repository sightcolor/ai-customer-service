package studio.jiangnan.history.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import studio.jiangnan.history.domain.ChatHistory;
import studio.jiangnan.history.vo.HistorySessionVO;


/**
 * 聊天历史记录Mapper
 */
@Mapper
public interface ChatHistoryMapper extends BaseMapper<ChatHistory> {
    // MyBatis-Plus 提供了基础的CRUD方法

    IPage<HistorySessionVO> selectSessionsByPage(IPage<?> page, @Param("userId") Long userId);
}