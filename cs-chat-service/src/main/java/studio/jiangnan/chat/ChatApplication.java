// cs-chat-service/src/main/java/studio/jiangnan/chat/ChatApplication.java
package studio.jiangnan.chat;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication(
        scanBasePackages = {"studio.jiangnan.chat", "studio.jiangnan.common"},
        exclude = {SecurityAutoConfiguration.class} // 禁用安全认证
)
@EnableDiscoveryClient
// 关键：扫描所有需要调用的其他服务的 Feign Client 接口
@EnableFeignClients(basePackages = {
        "studio.jiangnan.chat.client",
        "studio.jiangnan.history.client",
        "studio.jiangnan.knowledge.client",
        "studio.jiangnan.account.client" ,// 如果需要调用账号服务
})
public class ChatApplication {
    public static void main(String[] args) {
        SpringApplication.run(ChatApplication.class, args);
    }
}