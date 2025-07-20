package studio.jiangnan.system.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import studio.jiangnan.common.core.R;
import studio.jiangnan.system.dto.user.LoginDTO;
import studio.jiangnan.system.dto.user.RegisterDTO;
import studio.jiangnan.system.service.IUserService;
import studio.jiangnan.system.vo.user.TokenVO;

import javax.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired
    private IUserService userService;

    /**
     * 用户注册
     * @param registerDTO 注册请求体
     * @return 响应
     */
    @PostMapping("/register")
    public ResponseEntity<R<Void>> register(@Valid @RequestBody RegisterDTO registerDTO) {
        userService.register(registerDTO);
        // 返回 201 Created，使用 ResponseEntity
        return new ResponseEntity<>(R.success("注册成功", null), HttpStatus.CREATED);
    }
    /**
     * 用户登录接口
     *
     * @param loginDTO 登录数据传输对象，包含用户名和密码
     * @return 包含JWT的统一响应对象
     */
    @PostMapping("/login")
    public R<TokenVO> login(@Valid @RequestBody LoginDTO loginDTO) {
        // 1. 调用Service层执行登录逻辑
        TokenVO tokenVO = userService.login(loginDTO);

        // 2. 封装成统一响应对象并返回
        return R.success("登录成功", tokenVO);
    }
}