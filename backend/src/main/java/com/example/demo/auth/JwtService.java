package com.example.demo.auth;

import com.example.demo.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Service
public class JwtService {

    public enum TokenStatus { VALID, EXPIRED, INVALID }

    /** 区分"过期"与"无效"，让 401 响应能返回 TOKEN_EXPIRED / UNAUTHORIZED 两种 code。 */
    public record TokenResult(Claims claims, TokenStatus status) {}

    private final SecretKey key;
    private final long expireHours;

    public JwtService(AppProperties props) {
        byte[] bytes = props.jwt().secret().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET 至少需要 32 字节（HS256 最低要求），请配置足够长的随机密钥");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expireHours = props.jwt().expireHours();
    }

    public String generateToken(Long userId, String username, String role) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("username", username)
                .claim("role", role) // 角色进 token：过滤器直接映射 ROLE_VIP，hasRole 规则生效
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expireHours, ChronoUnit.HOURS)))
                .signWith(key)
                .compact();
    }

    public TokenResult parse(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            return new TokenResult(claims, TokenStatus.VALID);
        } catch (ExpiredJwtException e) {
            return new TokenResult(null, TokenStatus.EXPIRED);
        } catch (JwtException | IllegalArgumentException e) {
            return new TokenResult(null, TokenStatus.INVALID);
        }
    }
}
