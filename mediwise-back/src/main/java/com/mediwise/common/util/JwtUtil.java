package com.mediwise.common.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * JWT 签发与解析工具。
 * <p>载荷只有 subject（用户主键），不放昵称、手机号等敏感信息：
 * JWT 是「签名」而非「加密」，任何人都能解开看内容。</p>
 * <p>会话有效性不只看签名，还要求与 Redis 中保存的 token 一致，见
 * {@link com.mediwise.interceptor.JwtInterceptor}，因此支持「重复登录挤掉旧 token」。</p>
 *
 * @author mediwise
 * @date 2026/12/08
 */
@Slf4j
@Component
public class JwtUtil {

    /** HS256 要求密钥至少 256 位（32 字节），低于此值 jjwt 会直接抛异常 */
    private static final int MIN_SECRET_BYTES = 32;

    /** JWT HS256 对称签名密钥（配置项 {@code mediwise.jwt.secret}，启动时强制校验不少于 32 字节） */
    @Value("${mediwise.jwt.secret}")
    private String secret;

    /** token 有效期（秒），同时作为 Redis 中会话的 TTL */
    @Value("${mediwise.jwt.expiration}")
    private long expiration;

    /**
     * 启动自检：密钥不足 32 字节时直接让应用启动失败。
     * <p>宁可起不来，也不要带着一个可被离线爆破的会话密钥对外提供服务。</p>
     *
     * @throws IllegalStateException 密钥缺失或长度不足时抛出
     */
    @PostConstruct
    public void validateSecret() {
        int bytes = secret == null ? 0 : secret.getBytes(StandardCharsets.UTF_8).length;
        if (bytes < MIN_SECRET_BYTES) {
            throw new IllegalStateException(String.format(
                    "mediwise.jwt.secret 长度不足：当前 %d 字节，HS256 至少需要 %d 字节", bytes, MIN_SECRET_BYTES));
        }
    }

    /**
     * 构造签名密钥；secret 变更后所有已签发 token 自动失效。
     *
     * @return HS256 对称密钥
     */
    private SecretKey getKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 签发 token。
     *
     * @param userId 用户主键，格式为 {@code app_<账号>}
     * @return 紧凑格式的 JWT 字符串
     */
    public String generateToken(String userId) {
        Date now = new Date();
        Date expireDate = new Date(now.getTime() + expiration * 1000);
        return Jwts.builder()
                .subject(userId)
                .issuedAt(now)
                .expiration(expireDate)
                .signWith(getKey())
                .compact();
    }

    /**
     * 解析并验签 token。
     *
     * @param token 紧凑格式的 JWT
     * @return 载荷声明
     * @throws io.jsonwebtoken.JwtException 签名不合法、格式错误或已过期
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(getKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * 取出 token 中的用户主键。
     *
     * @param token 紧凑格式的 JWT
     * @return 用户主键
     * @throws io.jsonwebtoken.JwtException 验签失败
     */
    public String getUserIdFromToken(String token) {
        return parseToken(token).getSubject();
    }

    /**
     * 判断 token 是否已过期；任何解析异常都按「已过期」处理，调用方无需再捕获异常。
     *
     * @param token 紧凑格式的 JWT
     * @return 已过期或不合法返回 true
     */
    public boolean isTokenExpired(String token) {
        try {
            Claims claims = parseToken(token);
            return claims.getExpiration().before(new Date());
        } catch (Exception e) {
            return true;
        }
    }

    /**
     * 暴露有效期配置，供登录响应回填 expiresIn。
     *
     * @return token 有效期（秒）
     */
    public long getExpiration() {
        return expiration;
    }
}
