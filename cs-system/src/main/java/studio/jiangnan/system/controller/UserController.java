package studio.jiangnan.system.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import studio.jiangnan.common.core.R;
import studio.jiangnan.system.dto.user.ChangePasswordDTO;
import studio.jiangnan.system.service.IUserService;
import studio.jiangnan.system.vo.user.UserInfoVO;

import javax.validation.Valid;

/**
 * 用户控制器
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    @Autowired
    private IUserService userService;

    /**
     * 获取当前登录用户的详细信息
     *
     * @return 统一响应对象，包含用户详细信息
     */
    @GetMapping("/me")
    public R<UserInfoVO> getCurrentUser() {
        UserInfoVO userInfo = userService.getUserInfo();
        return R.success("查询成功", userInfo);
    }

    /**
     * 修改当前登录用户的密码
     *
     * @param changePasswordDTO 包含旧密码和新密码的请求体
     * @return 统一响应对象，表示操作成功
     */
    @PutMapping("/password") // 对应文档中的 PUT /users/password 路径
    public R<Void> changePassword(@Valid @RequestBody ChangePasswordDTO changePasswordDTO) {
        // 1. 调用Service层执行密码修改逻辑
        userService.changePassword(changePasswordDTO);

        // 2. 封装成统一响应对象并返回
        return R.success("密码修改成功");
    }
}