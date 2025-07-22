package studio.jiangnan.system.client;

import feign.Response;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;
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

    /**
     * 用于流式生成内容的方法
     * 注意：
     * 1. 端点是 ":streamGenerateContent"
     * 2. 返回类型是 feign.Response，获取原始响应流的关键
     */
    @PostMapping("/v1beta/models/{model}:streamGenerateContent")
    Response streamGenerateContent(@PathVariable("model") String model,
                                   @RequestBody GeminiRequest request,
                                   @RequestParam("key") String apiKey);
}