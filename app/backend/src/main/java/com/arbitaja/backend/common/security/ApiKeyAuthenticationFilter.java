package com.arbitaja.backend.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Authenticates score requests ({@code POST /v2/scoring/history}) with a personal API key in
 * {@code X-API-KEY}, and only those: the key can't log in or call another endpoint. A score
 * request without a valid key gets 401, even with a session cookie. The authentication lives
 * for this request only; no session is created.
 */
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    public static final String API_KEY_HEADER = "X-API-KEY";
    static final String SCORE_PATH = "/v2/scoring/history";

    private final AuthenticationManager authenticationManager;
    private final JsonErrorWriter errorWriter;

    public interface JsonErrorWriter {
        void write(HttpServletResponse response, String message) throws IOException;
    }

    public ApiKeyAuthenticationFilter(AuthenticationManager authenticationManager, JsonErrorWriter errorWriter) {
        this.authenticationManager = authenticationManager;
        this.errorWriter = errorWriter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !("POST".equals(request.getMethod()) && path.replaceAll("/+$", "").equals(SCORE_PATH));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        String secret = request.getHeader(API_KEY_HEADER);
        if (secret == null || secret.isBlank()) {
            errorWriter.write(response, "A personal API key is required in the X-API-KEY header");
            return;
        }
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(ApiKeyAuthenticationToken.unauthenticated(secret.trim()));
        } catch (AuthenticationException e) {
            errorWriter.write(response, "The API key is unknown, revoked or expired");
            return;
        }
        SecurityContext previous = SecurityContextHolder.getContext();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }
}
