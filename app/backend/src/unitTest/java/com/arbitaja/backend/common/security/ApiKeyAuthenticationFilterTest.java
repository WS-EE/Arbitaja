package com.arbitaja.backend.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ApiKeyAuthenticationFilterTest {

    private final AtomicReference<String> written = new AtomicReference<>();
    private final ApiKeyAuthenticationToken authenticated = ApiKeyAuthenticationToken.authenticated("scorer1", 5, 7, null);

    private ApiKeyAuthenticationFilter filter(AuthenticationManager manager) {
        return new ApiKeyAuthenticationFilter(manager, (response, message) -> {
            response.setStatus(401);
            written.set(message);
        });
    }

    @Test
    void scoreRequestWithValidKeyRunsAsTheKeysUserForThatRequestOnly() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v2/scoring/history");
        request.addHeader("X-API-KEY", "arb_secret");
        AtomicReference<Object> seen = new AtomicReference<>();
        MockFilterChain chain = new MockFilterChain(new jakarta.servlet.http.HttpServlet() {
            @Override
            protected void service(jakarta.servlet.http.HttpServletRequest req, jakarta.servlet.http.HttpServletResponse res) {
                seen.set(SecurityContextHolder.getContext().getAuthentication());
            }
        });

        filter(auth -> authenticated).doFilter(request, new MockHttpServletResponse(), chain);

        assertSame(authenticated, seen.get());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertNull(request.getSession(false));
    }

    @Test
    void scoreRequestWithoutKeyGets401() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter(auth -> authenticated).doFilter(new MockHttpServletRequest("POST", "/v2/scoring/history"), response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void scoreRequestWithBadKeyGets401() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v2/scoring/history");
        request.addHeader("X-API-KEY", "arb_wrong");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter(auth -> { throw new BadCredentialsException("no"); }).doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertEquals("The API key is unknown, revoked or expired", written.get());
    }

    @Test
    void otherRequestsIgnoreTheHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v2/user/auth");
        request.addHeader("X-API-KEY", "arb_secret");
        MockFilterChain chain = new MockFilterChain();

        filter(auth -> { throw new AssertionError("must not authenticate"); })
            .doFilter(request, new MockHttpServletResponse(), chain);

        assertSame(request, chain.getRequest());
    }

    private final ApiKeyAuthenticationToken agentKey =
        ApiKeyAuthenticationToken.authenticated("agent-3-lab", 9, 50, 3, ApiKeyAuthenticationToken.KIND_AGENT);

    @Test
    void agentPathsTakeAnAgentKey() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v2/scoring/agent/assignment");
        request.addHeader("X-API-KEY", "arb_agent");
        MockFilterChain chain = new MockFilterChain();

        filter(auth -> agentKey).doFilter(request, new MockHttpServletResponse(), chain);

        assertSame(request, chain.getRequest());
    }

    @Test
    void aPersonalKeyOnAnAgentPathGets401() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v2/scoring/agent/outcomes");
        request.addHeader("X-API-KEY", "arb_personal");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter(auth -> authenticated).doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertEquals("This path takes an agent key, not a personal API key", written.get());
        assertNull(chain.getRequest());
    }

    @Test
    void anAgentKeyOnTheScorePathGets401() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v2/scoring/history");
        request.addHeader("X-API-KEY", "arb_agent");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter(auth -> agentKey).doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertEquals("This path takes a personal API key, not an agent key", written.get());
        assertNull(chain.getRequest());
    }

    @Test
    void anAgentPathWithoutKeyGets401() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter(auth -> agentKey).doFilter(new MockHttpServletRequest("GET", "/v2/scoring/agent/assignment"), response,
            new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertEquals("An agent key is required in the X-API-KEY header", written.get());
    }
}
