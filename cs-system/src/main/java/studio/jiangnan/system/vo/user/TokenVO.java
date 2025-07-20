package studio.jiangnan.system.vo.user;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 令牌视图对象
 * 用于向前端返回登录成功后的JWT信息
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TokenVO {

    private String token;

    private String tokenHead;
}