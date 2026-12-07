package com.rehome.rehome.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

@Service
public class JwtService {

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Value("${app.jwt.access-token-expiration-ms}")
    private long accessTokenExpirationMs;

    // Khóa ký và parser chỉ phụ thuộc jwtSecret (không đổi khi app chạy) nên tạo một lần rồi dùng lại,
    // thay vì decode base64 + dựng parser ở mỗi request. Tạo lười ở lần dùng đầu tiên.
    private volatile SecretKey signingKey;
    private volatile JwtParser parser;

    public String generateAccessToken(UserDetails userDetails) {
        Map<String, Object> claims = new HashMap<>();
        String authorities = userDetails.getAuthorities().stream()
                .map(Object::toString)
                .reduce((a, b) -> a + "," + b)
                .orElse("");
        claims.put("roles", authorities);
        return buildToken(claims, userDetails.getUsername(), accessTokenExpirationMs);
    }

    private String buildToken(Map<String, Object> claims, String subject, long expirationMs) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
                .claims(claims)
                .subject(subject)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(getSigningKey())
                .compact();
    }

    public String extractEmail(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    private Claims extractAllClaims(String token) {
        return getParser()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * Kiểm chữ ký và giải mã token MỘT lần. Ném đúng các exception như extractEmail
     * (ExpiredJwtException, JwtException, IllegalArgumentException) để filter dùng lại Claims
     * cho cả email lẫn hạn token, thay vì giải mã 3 lần mỗi request.
     */
    public Claims parseClaims(String token) {
        return extractAllClaims(token);
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        final String email = extractEmail(token);
        return (email.equals(userDetails.getUsername())) && !isTokenExpired(token);
    }

    /** Như isTokenValid(String, UserDetails) nhưng dùng Claims đã giải mã sẵn từ parseClaims. */
    public boolean isTokenValid(Claims claims, UserDetails userDetails) {
        final String email = claims.getSubject();
        return (email.equals(userDetails.getUsername())) && !claims.getExpiration().before(new Date());
    }

    public boolean isTokenExpired(String token) {
        try {
            return extractExpiration(token).before(new Date());
        } catch (ExpiredJwtException e) {
            return true;
        }
    }

    private SecretKey getSigningKey() {
        SecretKey key = signingKey;
        if (key == null) {
            byte[] keyBytes = Decoders.BASE64.decode(jwtSecret);
            key = Keys.hmacShaKeyFor(keyBytes);
            signingKey = key;
        }
        return key;
    }

    private JwtParser getParser() {
        JwtParser p = parser;
        if (p == null) {
            p = Jwts.parser()
                    .verifyWith(getSigningKey())
                    .build();
            parser = p;
        }
        return p;
    }
}
