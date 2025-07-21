package studio.jiangnan.system.config; // 你的包名

import io.netty.channel.ChannelOption;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

import java.time.Duration;

@Configuration
public class WebClientConfig {

    // 【改动1】为了更符合语义，我们将属性名改为 base-url。
    // 请确保你的 application.yml/properties 文件中也做了对应修改。
    @Value("${ollama.base-url}")
    private String ollamaBaseUrl;

    /**
     * 【新增部分】
     * 创建一个专门用于流式传输的、无响应超时的HttpClient Bean。
     * 这是解决问题的核心。
     */
    @Bean
    public HttpClient streamingHttpClient() {
        // 配置一个连接池，这是一种良好的实践
        ConnectionProvider provider = ConnectionProvider.builder("ollama-stream-provider")
                .maxConnections(50) // 最大连接数
                .pendingAcquireTimeout(Duration.ofSeconds(45)) // 获取连接的等待超时时间
                .build();

        return HttpClient.create(provider)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 10000) // 连接超时设置为10秒
                // 【关键修复】禁用响应超时。
                // 这会阻止WebClient缓冲整个响应体来检查是否超时，从而实现真正的流式处理。
                .responseTimeout(null)
                .followRedirect(true);
    }

    /**
     * 【改动2】修改原有的ollamaWebClient Bean的创建方式。
     * 它现在会使用我们上面定义的、定制化的streamingHttpClient。
     *
     * @param streamingHttpClient Spring会自动注入我们上面定义的HttpClient Bean
     */
    @Bean("ollamaWebClient") // 保持Bean的名称不变
    public WebClient ollamaWebClient(HttpClient streamingHttpClient) {
        return WebClient.builder()
                .baseUrl(ollamaBaseUrl)
                // 【关键修复】将我们定制的HttpClient应用到WebClient上
                .clientConnector(new ReactorClientHttpConnector(streamingHttpClient))
                // 【增强】增加内存缓冲区大小以防万一。-1表示不限制。
                .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(-1))
                .build();
    }
}