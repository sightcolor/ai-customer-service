// 文件路径: src/main/java/studio/jiangnan/system/client/GeminiApiClient.java
package studio.jiangnan.system.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import studio.jiangnan.system.client.gemini.GeminiRequest;
import studio.jiangnan.system.client.gemini.GeminiResponse;

/**
 * 调用 Google Gemini API 的 Feign 客户端
 */
@FeignClient(name = "geminiApiClient", url = "${gemini.api.base-url}")
public interface GeminiApiClient {

    /**
     * 调用 Gemini 模型生成内容。
     *
     * @param modelName  要使用的模型名称, 例如 "gemini-1.5-flash-latest"
     * @param request    请求体，包含要发送的文本内容
     * @param apiKey     Google AI Studio 的 API Key
     * @return 来自 Gemini 的响应
     */
    @PostMapping("/v1beta/models/{modelName}:generateContent")
    GeminiResponse generateContent(
            @PathVariable("modelName") String modelName,
            @RequestBody GeminiRequest request,
            @RequestHeader("x-goog-api-key") String apiKey
    );
}