package studio.jiangnan.account.filter;


import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import studio.jiangnan.common.utils.JwtUtils;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationTokenFilter extends OncePerRequestFilter {

    private final JwtUtils jwtUtils;
    private final UserDetailsService userDetailsService;

    // --- 常量定义 ---
    private static final String TOKEN_HEADER = "Authorization";
    private static final String TOKEN_PREFIX = "Bearer ";
    // [新增] 定义流式接口的路径前缀和URL参数名
    private static final String STREAM_PATH_PREFIX = "/api/chat/stream/";
    private static final String TOKEN_QUERY_PARAM = "token";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String token = null;

        // --- 1. 获取 Token ---
        // 首先尝试从 Authorization Header 中获取
        String authHeader = request.getHeader(TOKEN_HEADER);
        if (StringUtils.hasText(authHeader) && authHeader.startsWith(TOKEN_PREFIX)) {
            token = authHeader.substring(TOKEN_PREFIX.length());
        }
        // [修改] 如果 Header 中没有，并且是流式接口的请求，则尝试从 URL Query Parameter 获取
        else if (request.getRequestURI().startsWith(STREAM_PATH_PREFIX)) {
            token = request.getParameter(TOKEN_QUERY_PARAM);
        }

        // --- 2. 验证 Token 并构建认证信息 ---
        // 只有当成功获取到 token 时才执行后续逻辑
        if (StringUtils.hasText(token)) {
            try {
                String username = jwtUtils.getUsernameFromToken(token);

                // 确保用户名存在，并且当前会话没有认证信息 (防止重复执行)
                if (StringUtils.hasText(username) && SecurityContextHolder.getContext().getAuthentication() == null) {

                    // 从数据库加载用户核心信息（即使权限在token里，加载用户信息也是必要的，例如检查账户是否被禁用等）
                    UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);

                    // 验证 token 是否有效（比对用户名，检查是否过期等）
                    if (jwtUtils.validateToken(token, userDetails.getUsername())) {

                        // 从token中解析出权限列表
                        List<String> authorityStrings = jwtUtils.getAuthoritiesFromToken(token);

                        // 将字符串权限转换为GrantedAuthority对象集合
                        Collection<? extends GrantedAuthority> authorities =
                                (authorityStrings == null) ? Collections.emptyList() :
                                        authorityStrings.stream()
                                                .map(SimpleGrantedAuthority::new)
                                                .collect(Collectors.toList());

                        // 创建认证凭证，将用户信息和从token解析出的权限放进去
                        UsernamePasswordAuthenticationToken authentication =
                                new UsernamePasswordAuthenticationToken(userDetails, null, authorities);

                        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                        // 将认证信息设置到 Spring Security 的上下文中
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    }
                }
            } catch (Exception e) {
                // 如果在解析或验证Token过程中出现任何异常（如过期、签名错误等）
                // 记录错误日志，但不要中断请求链。后续的安全检查会因为上下文中没有认证信息而正确地拒绝访问。
                this.logger.error("Could not set user authentication in security context", e);
            }
        }

        // --- 3. 继续执行过滤器链 ---
        // 无论是否认证成功，都必须调用此方法，将请求传递给下一个过滤器
        filterChain.doFilter(request, response);
    }
}