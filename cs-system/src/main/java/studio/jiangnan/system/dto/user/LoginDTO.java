package studio.jiangnan.system.dto.user;

import lombok.Data;

import javax.validation.constraints.NotEmpty;

/**
 * 登录数据传输对象
 * 用于接收前端的登录请求体
 */
@Data
public class LoginDTO {

    @NotEmpty(message = "用户名不能为空")
    private String username;

    @NotEmpty(message = "密码不能为空")
    private String password;
}