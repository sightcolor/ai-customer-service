// cs-account-api/src/.../account/client/UserClient.java
package studio.jiangnan.account.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import studio.jiangnan.account.vo.UserInfoVO;
import studio.jiangnan.common.core.R;

@FeignClient(name = "cs-account-service")
public interface UserClient {
    @GetMapping("/internal/user/{id}") // 内部接口加 /internal 前缀
    R<UserInfoVO> getUserInfoById(@PathVariable("id") Long id);
}