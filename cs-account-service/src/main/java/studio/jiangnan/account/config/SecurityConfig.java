// File: studio/jiangnan/system/config/SecurityConfig.java

package studio.jiangnan.account.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableGlobalMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.client.RestTemplate;
import studio.jiangnan.account.filter.JwtAuthenticationTokenFilter;

@Configuration
@EnableWebSecurity
@EnableGlobalMethodSecurity(prePostEnabled = true) // 启用方法级别的权限控制
public class SecurityConfig {

    @Autowired
    private JwtAuthenticationTokenFilter jwtAuthenticationTokenFilter;

    /**
     * 定义密码加密器
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 获取AuthenticationManager（认证管理器），用于登录接口的认证操作。
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }

    /**
     * 配置核心的安全过滤器链
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // 1. 禁用CSRF保护，因为我们使用无状态的JWT，不需要CSRF防护
                .csrf().disable()

                // 2. 设置Session管理策略为STATELESS（无状态）
                // 这告诉Spring Security不要创建或使用HttpSession
                .sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .and()

                // 3. 定义URL的授权规则
                .authorizeRequests()
                // 对于登录/注册等认证相关的接口，允许所有用户（包括匿名）访问
                .antMatchers("/api/auth/**").permitAll()

                // [关键] 对于流式接口，明确要求它必须经过认证
                // 即使我们的过滤器是从URL参数读取token，这个规则也确保了必须要有有效的认证信息才能访问
                .antMatchers("/api/chat/stream/**").authenticated()

                // 对于所有其他请求，都要求必须经过身份认证
                .anyRequest().authenticated();

        // 4. [核心] 将我们自定义的JWT过滤器添加到Spring Security的过滤器链中
        // 这个过滤器必须在 UsernamePasswordAuthenticationFilter 之前执行，
        // 因为我们需要先通过JWT解析出用户信息，填充到SecurityContext中。
        http.addFilterBefore(jwtAuthenticationTokenFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
