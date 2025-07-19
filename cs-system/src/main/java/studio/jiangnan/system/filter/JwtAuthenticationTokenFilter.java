package studio.jiangnan.system.filter;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import studio.jiangnan.common.utils.JwtUtils;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * JWT认证过滤器
 * 在每个受保护的请求进来时，检查请求头中是否包含有效的JWT。
 * 如果有效，则解析出用户信息，并将其放入Spring Security的上下文中，以便后续的授权检查。
 */
@Component
public class JwtAuthenticationTokenFilter extends OncePerRequestFilter {

    @Autowired
    private UserDetailsService userDetailsService;

    @Autowired
    private JwtUtils jwtUtils;

    @Value("${jwt.tokenHead}")
    private String tokenHead;
    private final String tokenHeader = "Authorization";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        // 1. 从请求头中获取Authorization字段
        String authHeader = request.getHeader(this.tokenHeader);

        // 2. 检查Header是否存在，并且是否以"Bearer "开头
        if (authHeader != null && authHeader.startsWith(this.tokenHead)) {
            // 截取掉"Bearer "前缀，得到真正的Token
            final String authToken = authHeader.substring(this.tokenHead.length());

            // 3. 从Token中解析出用户名
            String username = jwtUtils.getUsernameFromToken(authToken);

            // 4. 当Token有效，并且SecurityContext中当前没有认证信息时，进行认证
            if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {

                // 5. 根据用户名加载用户信息 (从数据库)
                UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);

                // 6. 验证Token的有效性（用户名匹配且未过期）
                if (jwtUtils.validateToken(authToken, userDetails.getUsername())) {

                    // 7. 创建一个已认证的Authentication对象
                    UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                            userDetails, null, userDetails.getAuthorities());
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                    // 8. 将Authentication对象设置到SecurityContext中
                    // 这样，Spring Security就知道当前用户已经登录了
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
        }

        // 9. 无论如何，都放行请求，让它继续走到下一个过滤器
        filterChain.doFilter(request, response);
    }
}