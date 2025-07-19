package studio.jiangnan.system.service;

import studio.jiangnan.system.dto.LoginDTO;
import studio.jiangnan.system.dto.RegisterDTO;
import studio.jiangnan.system.vo.TokenVO;
import studio.jiangnan.system.vo.UserInfoVO;

public interface IUserService {
    /**
     * 用户注册
     * @param registerDTO 注册信息
     */
    void register(RegisterDTO registerDTO);

    /**
     * 用户登录
     * @param loginDTO 登录信息
     */
    TokenVO login(LoginDTO loginDTO);

    UserInfoVO getUserInfo();


}