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
 * Authenticates the key-only paths with an API key in {@code X-API-KEY}, and only those: score requests
 * ({@code POST /v2/scoring/history}) with a personal key and the agent API ({@code /v2/scoring/agent/**})
 * with an agent key (decisions/0020.*, spec 0023). A key can't log in or call another endpoint, and either
 * kind on the other's path gets 401. A request on these paths without a valid key gets 401, even with a
 * session cookie. The authentication lives for this request only; no session is created.
 */
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    public static final String API_KEY_HEADER = "X-API-KEY";
    static final String SCORE_PATH = "/v2/scoring/history";
    /** The agent API (spec 0023): only agent keys. */
    static final String AGENT_PATH_PREFIX = "/v2/scoring/agent/";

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
        return requiredKind(request) == null;
    }

    /**
     * Which kind of key the path takes (decisions/0020.*): a personal key on {@code POST /v2/scoring/history},
     * an agent key on {@code /v2/scoring/agent/**}; {@code null} for every other path.
     */
    static String requiredKind(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length()).replaceAll("/+$", "");
        if ("POST".equals(request.getMethod()) && path.equals(SCORE_PATH)) {
            return ApiKeyAuthenticationToken.KIND_SCORE;
        }
        if ((path + "/").startsWith(AGENT_PATH_PREFIX)) {
            return ApiKeyAuthenticationToken.KIND_AGENT;
        }
        return null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        String kind = requiredKind(request);
        boolean agentPath = ApiKeyAuthenticationToken.KIND_AGENT.equals(kind);
        String secret = request.getHeader(API_KEY_HEADER);
        if (secret == null || secret.isBlank()) {
            errorWriter.write(response, agentPath
                ? "An agent key is required in the X-API-KEY header"
                : "A personal API key is required in the X-API-KEY header");
            return;
        }
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(ApiKeyAuthenticationToken.unauthenticated(secret.trim()));
        } catch (AuthenticationException e) {
            errorWriter.write(response, "The API key is unknown, revoked or expired");
            return;
        }
        if (!(authentication instanceof ApiKeyAuthenticationToken token) || !kind.equals(token.getKind())) {
            errorWriter.write(response, agentPath
                ? "This path takes an agent key, not a personal API key"
                : "This path takes a personal API key, not an agent key");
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
