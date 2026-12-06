package com.arbitaja.backend.scoring.adapter.in.web.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ApiKeyFilterTest {

    private final ApiKeyFilter filter = new ApiKeyFilter("secret-key");

    @Test
    void passesHistoryRequestWithCorrectKey() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v2/scoring/history");
        request.addHeader(ApiKeyFilter.API_KEY_HEADER, "secret-key");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void rejectsHistoryRequestWithWrongKey() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v2/scoring/history");
        request.addHeader(ApiKeyFilter.API_KEY_HEADER, "wrong");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void rejectsHistoryRequestWithoutKey() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v2/scoring/history");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void ignoresOtherPaths() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v2/scoring/dashboard/1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void stripsContextPathBeforeMatching() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v2/scoring/history");
        request.setContextPath("/api");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
    }
}
