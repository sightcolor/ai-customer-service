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
import studio.jiangnan.system.dto.LoginDTO;
import studio.jiangnan.system.dto.RegisterDTO;
import studio.jiangnan.system.mapper.UserMapper;
import studio.jiangnan.system.service.IUserService;
import studio.jiangnan.system.vo.TokenVO;
import studio.jiangnan.system.vo.UserInfoVO;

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
}