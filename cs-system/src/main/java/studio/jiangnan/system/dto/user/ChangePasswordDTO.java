package studio.jiangnan.system.dto.user;

import lombok.Data;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.Size;

/**
 * 修改密码数据传输对象
 * 用于接收前端的修改密码请求体
 *
 */
@Data
public class ChangePasswordDTO {

    @NotEmpty(message = "旧密码不能为空")
    private String oldPassword;

    @NotEmpty(message = "新密码不能为空")
    @Size(min = 6, max = 20, message = "新密码长度必须在6到20个字符之间")
    private String newPassword;
}