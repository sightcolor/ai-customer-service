package studio.jiangnan.common.utils;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * JWT (JSON Web Token) 工具类
 * 负责Token的生成、解析与校验。
 */
@Component
public class JwtUtils {

    private static final Logger log = LoggerFactory.getLogger(JwtUtils.class);
    private static final String CLAIM_KEY_USERNAME = "sub"; // "sub" 是JWT标准中声明主题的字段名
    private static final String CLAIM_KEY_CREATED = "created";

    // 配置文件中注入配置
    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expiration}")
    private Long expiration;

    /**
     * 根据用户名生成Token
     *
     * @param username 用户名
     * @return JWT字符串
     */
    public String generateToken(String username) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(CLAIM_KEY_USERNAME, username);
        claims.put(CLAIM_KEY_CREATED, new Date());
        return generateToken(claims);
    }

    /**
     * 从Token中获取用户名
     *
     * @param token JWT字符串
     * @return 用户名
     */
    public String getUsernameFromToken(String token) {
        String username;
        try {
            final Claims claims = getClaimsFromToken(token);
            username = claims.getSubject();
        } catch (Exception e) {
            username = null;
        }
        return username;
    }

    /**
     * 验证Token是否有效
     *
     * @param token       JWT字符串
     * @param username    用于校验的用户名
     * @return true如果有效，false如果无效
     */
    public boolean validateToken(String token, String username) {
        final String tokenUsername = getUsernameFromToken(token);
        return (tokenUsername.equals(username) && !isTokenExpired(token));
    }

    /**
     * 从Token中解析出Claims（负载）
     *
     * @param token JWT字符串
     * @return Claims对象
     */
    private Claims getClaimsFromToken(String token) {
        Claims claims;
        try {
            claims = Jwts.parser()
                    .setSigningKey(secret) // 使用密钥解析
                    .parseClaimsJws(token)
                    .getBody();
        } catch (Exception e) {
            log.warn("JWT格式验证失败: {}", token);
            claims = null;
        }
        return claims;
    }

    /**
     * 检查Token是否已过期
     *
     * @param token JWT字符串
     * @return true如果已过期，false如果未过期
     */
    private boolean isTokenExpired(String token) {
        final Date expirationDate = getExpirationDateFromToken(token);
        return expirationDate.before(new Date());
    }

    /**
     * 从Token中获取过期时间
     *
     * @param token JWT字符串
     * @return 过期时间
     */
    private Date getExpirationDateFromToken(String token) {
        final Claims claims = getClaimsFromToken(token);
        return claims.getExpiration();
    }

    /**
     * 从claims生成token
     */
    private String generateToken(Map<String, Object> claims) {
        return Jwts.builder()
                .setClaims(claims)
                .setExpiration(generateExpirationDate())
                .signWith(SignatureAlgorithm.HS512, secret) // 使用HS512算法和密钥签名
                .compact();
    }

    /**
     * 生成token的过期时间
     */
    private Date generateExpirationDate() {
        // 过期时间 = 当前时间 + 配置的有效时长（毫秒）
        return new Date(System.currentTimeMillis() + expiration * 1000);
    }
}