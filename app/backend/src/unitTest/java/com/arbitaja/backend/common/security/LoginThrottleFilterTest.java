package com.arbitaja.backend.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class LoginThrottleFilterTest {

    private final LoginThrottle throttle = new LoginThrottle(Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC));
    private final LoginThrottleFilter filter = new LoginThrottleFilter(throttle, (response, message) -> {
        response.setStatus(429);
        response.getWriter().write(message);
    });

    private MockHttpServletRequest login() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login-user");
        request.setParameter("username", "judge");
        request.setRemoteAddr("10.0.0.1");
        return request;
    }

    @Test
    void aLockedLoginGets429WithRetryAfterAndNeverReachesAuthentication() throws Exception {
        for (int i = 0; i < 5; i++) {
            throttle.recordFailure("judge", "10.0.0.1");
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(login(), response, chain);

        assertEquals(429, response.getStatus());
        assertEquals("900", response.getHeader("Retry-After"));
        assertEquals("Too many failed logins. Try again in 15 minutes.", response.getContentAsString());
        assertNull(chain.getRequest());
    }

    @Test
    void otherRequestsPassThrough() throws Exception {
        for (int i = 0; i < 20; i++) {
            throttle.recordFailure("u" + i, "10.0.0.1");
        }
        MockHttpServletRequest other = new MockHttpServletRequest("GET", "/v2/competition");
        other.setRemoteAddr("10.0.0.1");
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(other, new MockHttpServletResponse(), chain);

        assertNotNull(chain.getRequest());
    }
}
