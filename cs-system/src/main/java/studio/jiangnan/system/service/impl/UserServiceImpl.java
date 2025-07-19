package studio.jiangnan.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import studio.jiangnan.common.context.UserContext;
import studio.jiangnan.common.exception.ServiceException;
import studio.jiangnan.common.utils.JwtUtils;
import studio.jiangnan.system.domain.User;
import studio.jiangnan.system.dto.user.ChangePasswordDTO;
import studio.jiangnan.system.dto.user.LoginDTO;
import studio.jiangnan.system.dto.user.RegisterDTO;
import studio.jiangnan.system.mapper.UserMapper;
import studio.jiangnan.system.service.IUserService;
import studio.jiangnan.system.vo.user.TokenVO;
import studio.jiangnan.system.vo.user.UserInfoVO;

import java.time.LocalDateTime;
import java.util.stream.Collectors;

@Service
public class UserServiceImpl implements IUserService {

    private static final Logger log = LoggerFactory.getLogger(UserServiceImpl.class);

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private JwtUtils jwtUtils;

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

    @Override
    public TokenVO login(LoginDTO loginDTO) {
        // 1. 调用Spring Security的AuthenticationManager进行认证
        // 这个过程会自动调用实现的 UserDetailsServiceImpl.loadUserByUsername()
        // 以及使用 PasswordEncoder 比对密码
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(loginDTO.getUsername(), loginDTO.getPassword())
            );
        } catch (BadCredentialsException e) {
            // Spring Security在用户名或密码错误时会抛出此异常
            log.warn("登录失败: 用户 '{}' 凭据错误", loginDTO.getUsername());
            // 遵循规范，抛出自定义业务异常，并指定HTTP状态码401
            throw new ServiceException("用户名或密码错误", 401);
        } catch (Exception e) {
            // 捕获其他可能的认证异常，如账户锁定、禁用等
            log.error("登录时发生未知认证异常，用户: {}", loginDTO.getUsername(), e);
            throw new ServiceException("认证失败", 401);
        }

        // 2. 认证成功，从Authentication对象中获取用户信息主体
        UserDetails userDetails = (UserDetails) authentication.getPrincipal();

        // 3. 使用JWT工具类，根据用户名生成Token
        String token = jwtUtils.generateToken(userDetails.getUsername());

        // 4. 将Token封装到TokenVO中并返回
        return new TokenVO(token, "Bearer ");
    }

    @Override
    public UserInfoVO getUserInfo() {
        // 从UserContext获取当前用户的UserDetails
        UserDetails userDetails = UserContext.getCurrentUserDetails();
        if (userDetails == null) {
            throw new ServiceException("未认证用户", 401);
        }

        // 进行类型安全检查和转换
        if (userDetails instanceof User) {
            User currentUser = (User) userDetails;

            // 构建UserInfoVO
            UserInfoVO vo = new UserInfoVO();
            vo.setUserId(currentUser.getId());
            vo.setUsername(currentUser.getUsername());
            vo.setRoles(currentUser.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .collect(Collectors.toList()));

            return vo;
        } else {
            // 如果不是预期的User类型，抛出异常
            throw new ServiceException("用户类型不匹配", 500);
        }
    }

    @Override
    public void changePassword(ChangePasswordDTO changePasswordDTO) {
        // 1. 从UserContext获取当前登录用户的User对象 (已被Spring Security认证)
        UserDetails userDetails = UserContext.getCurrentUserDetails();
        if (userDetails == null) {
            // 这通常不应该发生，因为此接口需要认证
            throw new ServiceException("用户未登录，无法修改密码", 401);
        }
        if (!(userDetails instanceof User)) {
            log.error("SecurityContext中的Principal不是User类型，而是: {}", userDetails.getClass().getName());
            throw new ServiceException("认证信息异常", 500);
        }
        User currentUser = (User) userDetails;

        // 2. 从数据库加载完整的用户实体，以确保获取到最新的加密密码
        // 尽管currentUser已经有密码，但为了安全性和最新的数据，从数据库再次加载是最佳实践
        User userInDb = userMapper.selectById(currentUser.getId());
        if (userInDb == null) {
            // 用户可能已被删除，但JWT仍有效，这是一种异常情况
            log.error("尝试修改密码但用户ID {} 在数据库中不存在。", currentUser.getId());
            throw new ServiceException("用户账户异常，请联系管理员", 500);
        }

        // 3. 验证旧密码
        // passwordEncoder.matches(rawPassword, encodedPassword)
        // 这个方法会自动处理盐值和哈希比较
        if (!passwordEncoder.matches(changePasswordDTO.getOldPassword(), userInDb.getPassword())) {
            log.warn("用户 '{}' 尝试修改密码，但旧密码不正确。", currentUser.getUsername());
            throw new ServiceException("旧密码不正确", 400); // 遵循API文档，返回400
        }

        // 4. 加密新密码
        String newEncodedPassword = passwordEncoder.encode(changePasswordDTO.getNewPassword());

        // 5. 更新用户密码和更新时间
        userInDb.setPassword(newEncodedPassword);
        userInDb.setUpdateTime(LocalDateTime.now()); // 更新时间

        // 6. 保存到数据库
        // MyBatis-Plus 的 updateById 方法会根据ID更新非空的字段
        int rowsAffected = userMapper.updateById(userInDb);
        if (rowsAffected != 1) {
            log.error("修改用户 {} 密码时数据库更新失败，影响行数：{}", currentUser.getUsername(), rowsAffected);
            throw new ServiceException("密码修改失败，请重试", 500);
        }

        log.info("用户 '{}' 成功修改了密码。", currentUser.getUsername());
    }

    @Override
    public Long getCurrentUserId() {
        UserDetails userDetails = UserContext.getCurrentUserDetails();
        if (userDetails == null) {
            throw new ServiceException("未认证用户", 401);
        }

        if (userDetails instanceof User) {
            return ((User) userDetails).getId();
        } else {
            // 如果不是预期的User类型，抛出异常
            throw new ServiceException("用户类型不匹配", 500);
        }
    }
}