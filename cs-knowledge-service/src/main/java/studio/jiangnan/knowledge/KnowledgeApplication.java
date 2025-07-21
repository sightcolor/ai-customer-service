package studio.jiangnan.knowledge;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.security.config.annotation.method.configuration.EnableGlobalMethodSecurity;

/**
 * 知识库服务 - 主启动类
 */
@SpringBootApplication(
        scanBasePackages = {"studio.jiangnan.knowledge", "studio.jiangnan.common"},
        exclude = {SecurityAutoConfiguration.class} // 禁用安全认证
)
@EnableDiscoveryClient // 开启 Nacos 服务发现
@MapperScan("studio.jiangnan.knowledge.mapper") // 扫描 MyBatis Mapper 接口
// 如果知识库服务需要调用其他服务（例如，需要用户信息），则开启 Feign
@EnableGlobalMethodSecurity(prePostEnabled = true)
 @EnableFeignClients(basePackages = {"studio.jiangnan.account.client"})
public class KnowledgeApplication {

    public static void main(String[] args) {
        SpringApplication.run(KnowledgeApplication.class, args);
    }

}