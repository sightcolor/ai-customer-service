package studio.jiangnan.history; // 推荐使用新的包名

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 历史服务 - 主启动类
 */
@SpringBootApplication(
        scanBasePackages = {"studio.jiangnan.history", "studio.jiangnan.common"},
        exclude = {SecurityAutoConfiguration.class} // <--- 添加这一行来禁用安全认证
)
@EnableDiscoveryClient // 开启 Nacos 服务发现功能
@EnableFeignClients(basePackages = {"studio.jiangnan.account.client"}) // 如果需要调用其他服务，开启 Feign
@MapperScan("studio.jiangnan.history.mapper") // 扫描 MyBatis Mapper 接口
public class HistoryApplication {

    public static void main(String[] args) {
        SpringApplication.run(HistoryApplication.class, args);
    }

}