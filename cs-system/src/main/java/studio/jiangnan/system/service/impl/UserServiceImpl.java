package studio.jiangnan.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import studio.jiangnan.common.exception.ServiceException;
import studio.jiangnan.system.domain.User;
import studio.jiangnan.system.dto.RegisterDTO;
import studio.jiangnan.system.mapper.UserMapper;
import studio.jiangnan.system.service.IUserService;

@Service
public class UserServiceImpl implements IUserService {

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Override
    public void register(RegisterDTO registerDTO) {
        // 1. 检查用户名是否存在
        Long count = userMapper.selectCount(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, registerDTO.getUsername()));

        if (count > 0) {
            // 用户名已存在，抛出业务异常，HTTP状态码409
            throw new ServiceException("用户名已存在", 409);
        }

        // 2. 创建用户实体
        User user = new User();
        user.setUsername(registerDTO.getUsername());
        // 3. 对密码进行加密
        user.setPassword(passwordEncoder.encode(registerDTO.getPassword()));
        // 4. 设置默认角色 (遵循数据库设计)
        user.setRole("ROLE_USER");

        // 5. 插入数据库
        userMapper.insert(user);
    }
}