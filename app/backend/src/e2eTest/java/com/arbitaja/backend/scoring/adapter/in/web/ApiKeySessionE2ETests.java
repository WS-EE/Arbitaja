package com.arbitaja.backend.scoring.adapter.in.web;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class ApiKeySessionE2ETests extends ScoringWebE2EBase {

    @Test
    void personalKeysLeaveSessionsAlone() throws Exception {
        var competition = fixture.activeCompetition();
        int criterion = createCriterionLinkedToCompetition(competition.competitionId(), 2);
        String key = createPersonalApiKey(competition.competitionId());
        TestSecurityContextHolder.clearContext();

        assertNoSession(score(competition, criterion, key, 1));
        assertBrowserUnchanged(score(competition, criterion, key, 2));
    }

    private MockHttpServletRequestBuilder score(E2EFixture.ActiveCompetition competition, int criterion,
                                               String key, int points) {
        return post("/v2/scoring/history").header("X-API-KEY", key).contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("competition_id", competition.competitionId(),
                "competitor_id", competition.competitorId(), "criteria_id", criterion, "points", points)));
    }

    @Test
    void agentKeysLeaveSessionsAlone() throws Exception {
        String registered = mockMvc.perform(post("/v2/scoring/competition/{id}/agents", fixture.competition())
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"lab\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String key = objectMapper.readTree(registered).get("key").get("key").asText();
        TestSecurityContextHolder.clearContext();

        assertNoSession(get("/v2/scoring/agent/assignment").header("X-API-KEY", key));
        assertBrowserUnchanged(get("/v2/scoring/agent/assignment").header("X-API-KEY", key));
    }

    private void assertNoSession(MockHttpServletRequestBuilder request) throws Exception {
        var result = mockMvc.perform(request).andExpect(status().is2xxSuccessful()).andReturn();
        assertNull(result.getRequest().getSession(false));
    }

    private void assertBrowserUnchanged(MockHttpServletRequestBuilder request) throws Exception {
        fixture.noRolesUser();
        var browser = new MockHttpSession();
        String id = browser.getId();
        var login = new TestingAuthenticationToken(E2EFixture.NO_ROLES_USER, null, "ROLE_USER");
        browser.setAttribute(SPRING_SECURITY_CONTEXT_KEY, new SecurityContextImpl(login));

        // A servlet container sets the requested ID from the cookie. MockMvc's session() alone does not.
        var result = mockMvc.perform(request.session(browser).with(req -> {
            req.setRequestedSessionId(id);
            req.setRequestedSessionIdFromCookie(true);
            return req;
        })).andExpect(status().is2xxSuccessful()).andReturn();
        assertNull(result.getResponse().getCookie("JSESSIONID"));
        assertSame(browser, result.getRequest().getSession(false));
        assertEquals(id, browser.getId());
        var context = (SecurityContextImpl) browser.getAttribute(SPRING_SECURITY_CONTEXT_KEY);
        assertSame(login, context.getAuthentication());
    }
}
