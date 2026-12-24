package top.itfswl.sevendg.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import top.itfswl.sevendg.entity.UserEntity;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Service
public class JwtTokenService {

    @Value("${app.security.jwt-secret}")
    private String jwtSecret;

    @Value("${app.security.access-token-expire-minutes}")
    private long expiresInMinutes;

    @Value("${app.security.jwt-issuer}")
    private String issuer;

    private SecretKey secretKey;

    @PostConstruct
    public void init() {
        if (jwtSecret == null || jwtSecret.length() < 32 || !jwtSecret.matches("[!-~]+")) {
            throw new IllegalStateException("JWT_SECRET 必须包含至少 32 个可打印非空格 ASCII 字符，请使用独立随机值");
        }
        secretKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(UserEntity user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(user.getUsername())
                .issuer(issuer)
                .claim("role", user.getRoleType().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expiresInMinutes, ChronoUnit.MINUTES)))
                .signWith(secretKey)
                .compact();
    }

    public boolean isTokenValid(String token) {
        try {
            Claims claims = parseClaims(token);
            return claims.getExpiration().after(new Date());
        } catch (Exception ex) {
            return false;
        }
    }

    public String parseUsername(String token) {
        return parseClaims(token).getSubject();
    }

    public long getExpiresInMinutes() {
        return expiresInMinutes;
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
