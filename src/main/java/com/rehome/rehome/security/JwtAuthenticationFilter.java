package com.rehome.rehome.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rehome.rehome.dto.response.AccountBannedResult;
import com.rehome.rehome.dto.response.ApiResponse;
import com.rehome.rehome.entity.auth.Account;
import com.rehome.rehome.entity.enums.AccountStatus;
import com.rehome.rehome.exception.ErrorCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String HEADER_NAME = "Authorization";
    private static final String PREFIX = "Bearer ";

    public static final String AUTH_ERROR_ATTRIBUTE = "jwt.auth.error";

    private final JwtService jwtService;
    private final AccountDetailsServiceImpl userDetailsService;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        final String authHeader = request.getHeader(HEADER_NAME);

        if (authHeader == null || !authHeader.startsWith(PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }
        final String jwt = authHeader.substring(PREFIX.length());
        boolean banned = false;
        String banReason = null;

        try {
            // Giải mã token một lần, dùng lại Claims cho cả email lẫn kiểm hạn.
            final Claims claims = jwtService.parseClaims(jwt);
            final String email = claims.getSubject();

            if (email != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                Account account = (Account) userDetailsService.loadUserByUsername(email);

                if (jwtService.isTokenValid(claims, account)) {
                    if (account.getStatus() != AccountStatus.ACTIVE) {
                        banned = true;
                        banReason = account.getBanReason();
                    } else {
                        UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                                account, null, account.getAuthorities());
                        authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(authToken);
                    }
                }
            }
        } catch (ExpiredJwtException ex) {
            SecurityContextHolder.clearContext();
            request.setAttribute(AUTH_ERROR_ATTRIBUTE, ErrorCode.ACCESS_TOKEN_EXPIRED);
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ex) {
            SecurityContextHolder.clearContext();
            request.setAttribute(AUTH_ERROR_ATTRIBUTE, ErrorCode.ACCESS_TOKEN_INVALID);
        }

        if (banned) {
            writeBanned(response, banReason);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void writeBanned(HttpServletResponse response, String reason) throws IOException {
        ErrorCode ec = ErrorCode.ACCOUNT_BANNED;
        response.setStatus(ec.getStatus().value());
        response.setContentType("application/json;charset=UTF-8");
        ApiResponse<AccountBannedResult> body = new ApiResponse<>(
                new AccountBannedResult(reason), false, ec.getStatus().value(), ec.name(), ec.getDefaultMessage());
        objectMapper.writeValue(response.getWriter(), body);
    }
}
