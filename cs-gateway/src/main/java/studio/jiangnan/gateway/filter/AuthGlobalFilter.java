package studio.jiangnan.gateway.filter;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import studio.jiangnan.common.utils.JwtUtils; // 确保 JwtUtils 在 cs-common 中

import java.util.List;

/**
 * API 网关的全局认证过滤器
 * 负责统一校验所有请求的 JWT Token。
 */
@Component
@RequiredArgsConstructor
public class AuthGlobalFilter implements GlobalFilter, Ordered {

    private final JwtUtils jwtUtils;

    // 从配置文件注入白名单路径
    @Value("${jwt.ignore-urls}")
    private List<String> ignoreUrls;

    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    // --- 常量定义 ---
    private static final String TOKEN_PREFIX = "Bearer ";
    private static final String TOKEN_QUERY_PARAM = "token"; // 用于 SSE 的 token 参数

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        // 1. 路径白名单检查
        if (isUrlIgnored(path)) {
            // 如果是白名单路径（如登录/注册），直接放行
            return chain.filter(exchange);
        }

        // 2. 获取 Token (逻辑与原来一致，但使用 WebFlux API)
        String token = resolveToken(request);

        // 3. 验证 Token
        if (!StringUtils.hasText(token)) {
            // 如果没有 token，返回 401 Unauthorized
            return unauthorizedResponse(exchange);
        }

        try {
            // 从 Token 中解析用户名
            String username = jwtUtils.getUsernameFromToken(token);

            // 验证 Token 是否有效
            if (username == null || !jwtUtils.validateToken(token, username)) {
                // 如果 Token 无效，返回 401
                return unauthorizedResponse(exchange);
            }

            // === 核心：将认证信息传递给下游服务 ===
            // 从 Token 中解析出 userId 和 roles (这需要在 JwtUtils 中实现)
            Long userId = jwtUtils.getUserIdFromToken(token); // 假设 JwtUtils 有这个方法
            List<String> roles = jwtUtils.getAuthoritiesFromToken(token);

            // 创建一个新的 request，将用户信息放入请求头
            ServerHttpRequest modifiedRequest = request.mutate()
                    .header("X-User-Id", String.valueOf(userId))
                    .header("X-User-Roles", String.join(",", roles))
                    .build();

            // 使用修改后的 request 创建一个新的 exchange，并继续过滤器链
            return chain.filter(exchange.mutate().request(modifiedRequest).build());

        } catch (Exception e) {
            // 如果解析 Token 过程中出现任何异常，都返回 401
            return unauthorizedResponse(exchange);
        }
    }

    /**
     * 过滤器的执行顺序，数字越小，优先级越高。
     * 我们需要它在路由过滤器之前执行。
     */
    @Override
    public int getOrder() {
        return -100;
    }

    /**
     * 检查当前请求的 URL 是否在白名单中。
     */
    private boolean isUrlIgnored(String path) {
        if (ignoreUrls == null) {
            return false;
        }
        for (String pattern : ignoreUrls) {
            if (pathMatcher.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从请求中解析出 Token (支持 Header 和 SSE 的 URL 参数)。
     */
    private String resolveToken(ServerHttpRequest request) {
        // 1. 尝试从 Authorization Header 获取
        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(authHeader) && authHeader.startsWith(TOKEN_PREFIX)) {
            return authHeader.substring(TOKEN_PREFIX.length());
        }

        // 2. 尝试从 URL query parameter 获取 (适配 SSE 场景)
        return request.getQueryParams().getFirst(TOKEN_QUERY_PARAM);
    }

    /**
     * 返回一个 401 Unauthorized 的响应。
     */
    private Mono<Void> unauthorizedResponse(ServerWebExchange exchange) {
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        return exchange.getResponse().setComplete();
    }
}