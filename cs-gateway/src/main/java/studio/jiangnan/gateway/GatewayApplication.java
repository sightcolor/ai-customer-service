// cs-gateway/src/main/java/studio/jiangnan/gateway/GatewayApplication.java
package studio.jiangnan.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@SpringBootApplication(
        scanBasePackages = {"studio.jiangnan.gateway", "studio.jiangnan.common"},
        // 网关不需要连接数据库，排除数据源自动配置
        exclude = {DataSourceAutoConfiguration.class}
)
@EnableDiscoveryClient
public class GatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}