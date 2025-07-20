package studio.jiangnan.system.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import studio.jiangnan.common.exception.ServiceException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Ollama HTTP客户端
 * 负责将Java业务请求转换为对Ollama服务的HTTP请求，并实时处理流式响应。
 */
@Component
public class OllamaClient {

    private static final Logger log = LoggerFactory.getLogger(OllamaClient.class);

    @Value("${ollama.api.url}")
    private String ollamaApiUrl;

    @Autowired
    private RestTemplate restTemplate;

    /**
     * 向Ollama发起流式聊天请求，并实时处理每一行响应。
     *
     * @param request      请求体
     * @param lineConsumer 每一行JSON数据的消费者回调函数
     * @param stopFlag     一个原子布尔值，用于从外部通知此方法停止读取
     */
    public void streamChat(OllamaChatRequest request, Consumer<String> lineConsumer, AtomicBoolean stopFlag) {
        String url = ollamaApiUrl + "/api/chat";
        RequestEntity<OllamaChatRequest> requestEntity = RequestEntity
                .post(URI.create(url))
                .accept(MediaType.APPLICATION_OCTET_STREAM) // 明确接受流式数据
                .body(request);

        try {
            restTemplate.execute(url, HttpMethod.POST,
                    restTemplate.httpEntityCallback(requestEntity, OllamaChatRequest.class),
                    (ClientHttpResponse response) -> {
                        if (response.getStatusCode().isError()) {
                            String errorBody = new BufferedReader(new InputStreamReader(response.getBody(), StandardCharsets.UTF_8))
                                    .lines().collect(Collectors.joining("\n"));
                            log.error("Ollama服务返回错误状态码: {}，错误信息: {}", response.getStatusCode(), errorBody);
                            if (response.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE) {
                                throw new ServiceException("LLM服务不可用，请稍后再试", 503);
                            } else {
                                throw new ServiceException("LLM服务请求失败: " + errorBody, response.getStatusCode().value());
                            }
                        }

                        // 使用 try-with-resources 确保 reader 在任何情况下都能被关闭
                        try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.getBody(), StandardCharsets.UTF_8))) {
                            String line;
                            // !stopFlag.get()，用于外部中断
                            while (!stopFlag.get() && (line = reader.readLine()) != null) {
                                if (!line.trim().isEmpty()) {
                                    // 每读到一行，就立即调用回调函数
                                    lineConsumer.accept(line);
                                }
                            }
                            if (stopFlag.get()) {
                                log.info("Ollama流式读取被外部信号主动停止。");
                            } else {
                                log.info("Ollama流已自然结束。");
                            }
                        } catch (IOException e) {
                            // 这个异常一般发生在网络中断或流被强制关闭时
                            log.warn("读取Ollama响应流时发生IO异常: {}", e.getMessage());
                            // 重新抛出，让上层知道流处理已中断
                            throw new ServiceException("LLM响应流读取中断", 500);
                        }
                        return null; // ResponseExtractor 需要一个返回值，返回null即可
                    });
        } catch (Exception e) {
            // 捕获所有类型的异常，包括RestClientException和我们内部抛出的ServiceException
            log.error("调用Ollama服务时发生错误: {}", e.getMessage(), e);
            if (e instanceof ServiceException) {
                throw (ServiceException) e;
            }
            throw new ServiceException("LLM服务连接失败或不可用", 503);
        }
    }
}