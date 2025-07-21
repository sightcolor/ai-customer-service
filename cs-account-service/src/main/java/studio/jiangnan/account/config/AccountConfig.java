// cs-account-service/src/.../account/config/AccountConfig.java
package studio.jiangnan.account.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import studio.jiangnan.common.utils.JwtUtils;

@Configuration
public class AccountConfig {

    @Bean
    public JwtUtils jwtUtils() {
        return new JwtUtils();
    }
}