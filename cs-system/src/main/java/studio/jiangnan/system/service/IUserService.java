package studio.jiangnan.system.service;

import studio.jiangnan.system.dto.user.ChangePasswordDTO;
import studio.jiangnan.system.dto.user.LoginDTO;
import studio.jiangnan.system.dto.user.RegisterDTO;
import studio.jiangnan.system.vo.user.TokenVO;
import studio.jiangnan.system.vo.user.UserInfoVO;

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

    /**
     * 获取当前登录用户的详细信息
     *
     * @return 用户信息视图对象
     */
    UserInfoVO getUserInfo();

    /**
     * 修改当前登录用户的密码
     *
     * @param changePasswordDTO 包含旧密码和新密码的数据传输对象
     */
    void changePassword(ChangePasswordDTO changePasswordDTO);


    /**
     * 获取当前已登录用户的ID
     * @return 当前用户ID
     */
    Long getCurrentUserId();
}