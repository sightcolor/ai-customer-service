package studio.jiangnan.common.utils;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
// 注意：这个类不再需要 @Component 注解
// 它会在需要它的服务中（账号服务、网关）通过 @Bean 方法显式创建

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * JWT (JSON Web Token) 工具类 (微服务增强版)
 * 支持 userId 和权限列表。
 */
@Slf4j
public class JwtUtils {

    // --- 定义 Claim 的 Key ---
    private static final String CLAIM_KEY_USER_ID = "userId";
    private static final String CLAIM_KEY_CREATED = "created";
    private static final String CLAIM_KEY_AUTHORITIES = "authorities";

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expiration}")
    private Long expiration;

    // ==================== [START OF CHANGE] ====================

    /**
     * 【新增】根据用户信息生成Token (推荐使用此方法)
     *
     * @param userId      用户ID
     * @param username    用户名
     * @param authorities 权限列表
     * @return JWT字符串
     */
    public String generateToken(Long userId, String username, List<String> authorities) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(CLAIM_KEY_USER_ID, userId); // 将 userId 放入 claims
        claims.put(CLAIM_KEY_AUTHORITIES, authorities);
        claims.put(CLAIM_KEY_CREATED, new Date());
        return generateToken(claims, username);
    }

    /**
     * 【新增】从Token中获取用户ID
     *
     * @param token JWT字符串
     * @return 用户ID，如果解析失败则返回 null
     */
    public Long getUserIdFromToken(String token) {
        try {
            final Claims claims = getClaimsFromToken(token);
            if (claims == null) {
                return null;
            }
            // 从 claims 中获取 userId，并转换为 Long 类型
            return claims.get(CLAIM_KEY_USER_ID, Long.class);
        } catch (Exception e) {
            log.warn("从Token获取用户ID失败", e);
            return null;
        }
    }

    // ===================== [END OF CHANGE] =====================

    /**
     * 【保留】兼容旧的生成Token方法
     *
     * @param username    用户名
     * @param authorities 权限列表
     * @return JWT字符串
     */
    public String generateToken(String username, List<String> authorities) {
        // 为了兼容，userId 暂时设为 null
        return generateToken(null, username, authorities);

    }

    /**
     * 从Token中获取用户名
     */
    public String getUsernameFromToken(String token) {
        try {
            final Claims claims = getClaimsFromToken(token);
            return claims != null ? claims.getSubject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 从Token中获取权限列表
     */
    public List<String> getAuthoritiesFromToken(String token) {
        try {
            final Claims claims = getClaimsFromToken(token);
            return claims != null ? claims.get(CLAIM_KEY_AUTHORITIES, List.class) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 验证Token是否有效
     */
    public boolean validateToken(String token, String username) {
        final String tokenUsername = getUsernameFromToken(token);
        return (username != null && username.equals(tokenUsername) && !isTokenExpired(token));
    }

    /**
     * 从Token中解析出Claims（负载）
     */
    public Claims getClaimsFromToken(String token) {
        if (secret == null) {
            log.error("JWT Secret 未配置，无法解析 Token！");
            return null;
        }
        try {
            return Jwts.parser()
                    .setSigningKey(secret)
                    .parseClaimsJws(token)
                    .getBody();
        } catch (Exception e) {
            log.warn("JWT格式验证失败: {}", e.getMessage());
            return null;
        }
    }

    private boolean isTokenExpired(String token) {
        try {
            final Date expirationDate = getExpirationDateFromToken(token);
            return expirationDate != null && expirationDate.before(new Date());
        } catch (Exception e) {
            return true;
        }
    }

    private Date getExpirationDateFromToken(String token) {
        final Claims claims = getClaimsFromToken(token);
        return claims != null ? claims.getExpiration() : null;
    }

    private String generateToken(Map<String, Object> claims, String subject) {
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(subject)
                .setExpiration(generateExpirationDate())
                .signWith(SignatureAlgorithm.HS512, secret)
                .compact();
    }

    private Date generateExpirationDate() {
        return new Date(System.currentTimeMillis() + expiration * 1000);
    }
}