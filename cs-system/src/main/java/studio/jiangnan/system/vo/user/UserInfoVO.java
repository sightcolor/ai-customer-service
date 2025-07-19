package studio.jiangnan.system.vo.user;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

/**
 * 用户信息视图对象
 * 用于向前端返回当前登录用户的详细信息
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserInfoVO {

    private Long userId;

    private String username;

    private List<String> roles;
}