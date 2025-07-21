package studio.jiangnan.system.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ResolvableType;
import org.springframework.core.codec.StringDecoder;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import studio.jiangnan.common.exception.ServiceException;

import java.nio.charset.StandardCharsets;
import java.util.Collections;

/**
 * Ollama HTTP客户端 (最终修复版)
 * 核心修复：通过处理原始字节流 (DataBuffer) 并使用流式解码器 (StringDecoder)
 * 来绕过WebClient的响应体缓冲问题，实现真正的端到端流式处理。
 */
@Component
public class OllamaClient {

    private static final Logger log = LoggerFactory.getLogger(OllamaClient.class);

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final StringDecoder stringDecoder; // 用于流式解码

    public OllamaClient(@Qualifier("ollamaWebClient") WebClient webClient, ObjectMapper objectMapper) {
        this.webClient = webClient;
        this.objectMapper = objectMapper;
        // 使用构造函数来创建实例，这是兼容所有版本的方式
        this.stringDecoder = StringDecoder.allMimeTypes(true);
    }

    /**
     * 以流式方式与Ollama聊天，并返回一个真正的、实时的、包含内容的响应式流。
     *
     * @param request 聊天请求对象。
     * @return 一个Flux<String>，每个元素是Ollama返回的一个内容块。
     */
    public Flux<String> streamChat(OllamaChatRequest request) {
        log.info("向Ollama发起【真正的】流式请求, model: {}", request.getModel());

        // 1. 获取最底层的、未经缓冲的原始字节流
        Flux<DataBuffer> dataBufferFlux = webClient.post()
                .uri("/api/chat")
                .accept(MediaType.APPLICATION_STREAM_JSON, new MediaType("application", "x-ndjson"))
                .bodyValue(request)
                .retrieve()
                .onStatus(
                        status -> status.isError(),
                        clientResponse -> clientResponse.bodyToMono(String.class)
                                .flatMap(errorBody -> {
                                    log.error("Ollama服务返回错误状态码: {}，错误信息: {}", clientResponse.statusCode(), errorBody);
                                    return Mono.error(new ServiceException("LLM服务请求失败: " + errorBody, clientResponse.statusCode().value()));
                                })
                )
                // 【关键】获取原始字节流，而不是解码后的字符串流
                .bodyToFlux(DataBuffer.class);

        // 2. 将原始字节流实时解码为按行分割的字符串流
        return stringDecoder.decode(dataBufferFlux,
                        ResolvableType.forClass(String.class),
                        null,
                        Collections.emptyMap())
                // --- 流生命周期日志 ---
                .doOnSubscribe(subscription -> log.info("成功订阅Ollama【字节】响应流。"))
                .doOnNext(line -> log.info("从Ollama流式解码出一行: {}", line)) // 改为INFO级别，确保我们能看到
                .doOnError(error -> log.error("处理Ollama响应流时发生错误。", error))
                .doOnComplete(() -> log.info("Ollama响应流已自然结束。"))
                .doOnCancel(() -> log.warn("Ollama响应流被下游取消。"));
    }

    /**
     * 这个辅助方法保持不变，因为它处理的是已经解码好的单行JSON字符串。
     */
    public String parseContentFromChunk(String jsonChunk) {
        try {
            com.fasterxml.jackson.databind.JsonNode node = objectMapper.readTree(jsonChunk);
            if (node.has("message") && node.get("message").has("content")) {
                return node.get("message").get("content").asText();
            }
            if (node.has("response")) {
                return node.get("response").asText();
            }
        } catch (Exception e) {
            log.warn("解析Ollama JSON块失败: '{}', 错误: {}", jsonChunk, e.getMessage());
        }
        return "";
    }
}