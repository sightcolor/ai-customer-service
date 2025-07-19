package studio.jiangnan.system.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.RequestEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResponseExtractor;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import studio.jiangnan.common.exception.ServiceException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Ollama HTTP客户端
 * 负责将Java业务请求转换为对Ollama服务的HTTP请求，并解析其响应。
 */
@Component
public class OllamaClient {

    private static final Logger log = LoggerFactory.getLogger(OllamaClient.class);

    @Value("${ollama.api.url}")
    private String ollamaApiUrl;

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 向Ollama发起流式聊天请求
     *
     * @param request 请求体，包含模型、消息等
     * @return 响应的JSON行列表（一次性读完）
     */
    public List<String> streamChat(OllamaChatRequest request) {
        String url = ollamaApiUrl + "/api/chat";
        RequestEntity<OllamaChatRequest> requestEntity = RequestEntity
                .post(URI.create(url))
                .body(request);

        try {
            return restTemplate.execute(url, HttpMethod.POST,
                    restTemplate.httpEntityCallback(requestEntity, OllamaChatRequest.class),
                    new ResponseExtractor<List<String>>() {
                        @Override
                        public List<String> extractData(ClientHttpResponse response) throws IOException {
                            if (response.getStatusCode().isError()) {
                                String errorBody = new BufferedReader(new InputStreamReader(response.getBody(), StandardCharsets.UTF_8))
                                        .lines().collect(java.util.stream.Collectors.joining("\n"));
                                log.error("Ollama服务返回错误状态码: {}，错误信息: {}", response.getStatusCode(), errorBody);
                                if (response.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE) {
                                    throw new ServiceException("LLM服务不可用，请稍后再试", 503);
                                } else {
                                    throw new ServiceException("LLM服务请求失败: " + errorBody, response.getStatusCode().value());
                                }
                            }

                            // 在此处一次性读取所有行
                            BufferedReader reader = new BufferedReader(new InputStreamReader(response.getBody(), StandardCharsets.UTF_8));
                            List<String> lines = new ArrayList<>();
                            String line;
                            try {
                                while ((line = reader.readLine()) != null) {
                                    if (!line.trim().isEmpty()) {
                                        lines.add(line);
                                    }
                                }
                            } finally {
                                // 确保 reader 关闭
                                try {
                                    reader.close();
                                    log.debug("Ollama响应流 BufferedReader 已关闭。");
                                } catch (IOException e) {
                                    log.warn("关闭Ollama响应流 BufferedReader 失败: {}", e.getMessage());
                                }
                            }
                            if (lines.isEmpty()) {
                                log.warn("Ollama响应流为空，没有读取到任何JSON行。");
                            } else {
                                log.debug("成功读取 {} 行Ollama响应。", lines.size());
                            }
                            return lines;
                        }
                    });
        } catch (RestClientException e) {
            log.error("调用Ollama服务发生连接或传输错误: {}", e.getMessage(), e);
            throw new ServiceException("LLM服务连接失败或不可用", 503);
        }
    }
}