// cs-gateway/src/main/java/studio/jiangnan/gateway/config/GatewayConfig.java
package studio.jiangnan.gateway.GatewayConfig;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import studio.jiangnan.common.utils.JwtUtils;

@Configuration
public class GatewayConfig {

    /**
     * 显式地为网关服务创建一个 JwtUtils Bean。
     * Spring 在启动时会扫描到这个 @Bean 注解，并创建 JwtUtils 的实例，
     * 这样 AuthGlobalFilter 就能成功注入它了。
     * @return 一个 JwtUtils 实例
     */
    @Bean
    public JwtUtils jwtUtils() {
        return new JwtUtils();
    }
}