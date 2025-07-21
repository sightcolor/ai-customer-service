package studio.jiangnan.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import studio.jiangnan.account.domain.User;


@Mapper
public interface UserMapper extends BaseMapper<User> {
    // BaseMapper已提供足够的方法，暂无需自定义
}