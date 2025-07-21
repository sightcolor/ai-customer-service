// cs-chat-service/src/main/java/studio/jiangnan/chat/config/AppConfig.java
package studio.jiangnan.chat.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

@Configuration
public class AppConfig {

    /**
     * 创建一个 RestTemplate Bean，并将其放入 Spring 容器中。
     * 这样，其他任何需要它的地方 (比如 OllamaClient) 都可以通过 @Autowired 注入。
     * @return 一个 RestTemplate 实例
     */
    @Bean
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }
}