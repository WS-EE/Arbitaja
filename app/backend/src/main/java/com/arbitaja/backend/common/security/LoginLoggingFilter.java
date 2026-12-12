package com.arbitaja.backend.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.log4j.Log4j2;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Logs every login attempt (username only) before Spring Security processes it.
 * Registered inside the security filter chain by {@link SecurityConfig}.
 */
@Log4j2
public class LoginLoggingFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        if ("POST".equals(request.getMethod()) && request.getRequestURI().endsWith("/login-user")) {
            log.info("Login attempt with username: {} from {}", request.getParameter("username"), request.getRemoteAddr());
        }
        filterChain.doFilter(request, response);
    }
}
