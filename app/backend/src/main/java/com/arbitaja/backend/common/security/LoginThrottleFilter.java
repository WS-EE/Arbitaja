package com.arbitaja.backend.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.log4j.Log4j2;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;

/** Answers 429 to a login from an account and address that {@link LoginThrottle} has locked (spec 0018). */
@Log4j2
public class LoginThrottleFilter extends OncePerRequestFilter {

    /** Writes the 429 JSON body; SecurityConfig owns the error format. */
    public interface TooManyRequestsWriter {
        void write(HttpServletResponse response, String message) throws IOException;
    }

    private final LoginThrottle throttle;
    private final TooManyRequestsWriter writer;

    public LoginThrottleFilter(LoginThrottle throttle, TooManyRequestsWriter writer) {
        this.throttle = throttle;
        this.writer = writer;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        if (isLogin(request)) {
            Optional<Duration> blocked = throttle.blockedFor(request.getParameter("username"), request.getRemoteAddr());
            if (blocked.isPresent()) {
                long minutes = Math.max(1, (blocked.get().toSeconds() + 59) / 60);
                log.warn("Login refused, too many failures: username {} from {}", request.getParameter("username"),
                    request.getRemoteAddr());
                response.setHeader("Retry-After", String.valueOf(blocked.get().toSeconds()));
                writer.write(response, "Too many failed logins. Try again in " + minutes
                    + (minutes == 1 ? " minute." : " minutes."));
                return;
            }
        }
        chain.doFilter(request, response);
    }

    static boolean isLogin(HttpServletRequest request) {
        return "POST".equals(request.getMethod()) && request.getRequestURI().endsWith("/login-user");
    }
}
