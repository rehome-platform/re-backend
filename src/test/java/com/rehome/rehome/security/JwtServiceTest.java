package com.rehome.rehome.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "dGVzdC1vbmx5LXNlY3JldC1rZXktZm9yLXJlaG9tZS0zMi1ieXRlcw==";
    private static final String OTHER_SECRET = "b3RoZXItdGVzdC1zZWNyZXQta2V5LWZvci1yZWhvbWUtMzItYnl0ZXM=";

    private JwtService jwtService;
    private UserDetails alice;

    @BeforeEach
    void setUp() {
        jwtService = newService(SECRET, 900_000L);
        alice = User.withUsername("alice@example.com").password("x").authorities(List.of()).build();
    }

    private static JwtService newService(String secret, long expirationMs) {
        JwtService service = new JwtService();
        ReflectionTestUtils.setField(service, "jwtSecret", secret);
        ReflectionTestUtils.setField(service, "accessTokenExpirationMs", expirationMs);
        return service;
    }

    @Test
    void parseClaims_andStringPath_agreeOnValidToken() {
        String token = jwtService.generateAccessToken(alice);

        Claims claims = jwtService.parseClaims(token);

        assertThat(claims.getSubject()).isEqualTo("alice@example.com");
        assertThat(jwtService.extractEmail(token)).isEqualTo("alice@example.com");
        assertThat(jwtService.isTokenValid(claims, alice)).isTrue();
        assertThat(jwtService.isTokenValid(token, alice)).isTrue();
    }

    @Test
    void isTokenValid_false_whenTokenBelongsToAnotherUser() {
        String token = jwtService.generateAccessToken(alice);
        UserDetails bob = User.withUsername("bob@example.com").password("x").authorities(List.of()).build();

        assertThat(jwtService.isTokenValid(jwtService.parseClaims(token), bob)).isFalse();
        assertThat(jwtService.isTokenValid(token, bob)).isFalse();
    }

    @Test
    void parseClaims_throwsExpired_likeExtractEmail() {
        String expired = newService(SECRET, -1_000L).generateAccessToken(alice);

        assertThatThrownBy(() -> jwtService.parseClaims(expired)).isInstanceOf(ExpiredJwtException.class);
        assertThatThrownBy(() -> jwtService.extractEmail(expired)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void parseClaims_rejectsTokenSignedWithAnotherKey() {
        String foreign = newService(OTHER_SECRET, 900_000L).generateAccessToken(alice);

        assertThatThrownBy(() -> jwtService.parseClaims(foreign)).isInstanceOf(JwtException.class);
    }

    @Test
    void parseClaims_rejectsMalformedToken() {
        assertThatThrownBy(() -> jwtService.parseClaims("not-a-jwt")).isInstanceOf(JwtException.class);
    }
}
