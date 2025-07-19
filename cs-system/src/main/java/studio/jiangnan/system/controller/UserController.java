package studio.jiangnan.system.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import studio.jiangnan.common.core.R;
import studio.jiangnan.system.service.IUserService;
import studio.jiangnan.system.vo.UserInfoVO;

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
}