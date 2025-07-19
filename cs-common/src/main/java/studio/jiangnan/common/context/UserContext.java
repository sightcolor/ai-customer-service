package studio.jiangnan.common.context;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails; // 只导入UserDetails接口

/**
 * 用户上下文持有器
 * 提供便捷方式获取当前操作用户的信息（通过UserDetails接口）。
 * 依赖于 JwtAuthenticationTokenFilter 将 UserDetails（实际是User对象）设置到 SecurityContextHolder。
 */
public class UserContext {

    /**
     * 获取当前登录用户的UserDetails对象。
     * 这个方法返回的是Spring Security的UserDetails接口，
     * 如果需要访问我们自定义User实体特有的字段（如getId()），
     * 需要在调用方（通常是Service层）进行安全的类型转换。
     *
     * @return 当前用户的UserDetails对象，如果未登录则返回null。
     */
    public static UserDetails getCurrentUserDetails() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        // 检查Authentication是否不为null，并且其Principal是UserDetails类型
        if (authentication != null && authentication.getPrincipal() instanceof UserDetails) {
            return (UserDetails) authentication.getPrincipal();
        }
        return null;
    }

    // 移除 getCurrentUserId() 和 getCurrentUsername() 方法，因为它们直接依赖User实体
    // 这些方法现在应该在Service层实现，那里User实体是可见的
}