package studio.jiangnan.account.service;


import studio.jiangnan.account.dto.ChangePasswordDTO;
import studio.jiangnan.account.dto.LoginDTO;
import studio.jiangnan.account.dto.RegisterDTO;
import studio.jiangnan.account.vo.TokenVO;
import studio.jiangnan.account.vo.UserInfoVO;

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