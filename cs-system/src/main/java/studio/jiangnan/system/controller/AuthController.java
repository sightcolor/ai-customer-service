package studio.jiangnan.system.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import studio.jiangnan.common.core.R;
import studio.jiangnan.system.dto.RegisterDTO;
import studio.jiangnan.system.service.IUserService;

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
        // 为了严格遵守接口文档返回 201 Created，我们使用 ResponseEntity
        return new ResponseEntity<>(R.success("注册成功", null), HttpStatus.CREATED);
    }
}