package com.arbitaja.backend.common.security;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class RememberMeE2ETests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PasswordEncoder encoder;

    @Autowired
    private SessionRegistry sessions;

    @Value("${server.servlet.session.cookie.secure}")
    private boolean secureCookies;

    private final String username = E2EFixture.unique("remember");
    private final String password = UUID.randomUUID().toString();

    @BeforeEach
    void createLogin() {
        jdbc.update("""
            INSERT INTO "user" (username, salted_password, login_enabled) VALUES (?, ?, true)
            """, username, encoder.encode(password));
    }

    private ResultActions login(boolean rememberMe) throws Exception {
        return mockMvc.perform(post("/login-user")
                .param("username", username).param("password", password)
                .param("rememberMe", Boolean.toString(rememberMe)))
            .andExpect(status().isOk());
    }

    private Cookie loginWithRememberMe() throws Exception {
        return login(true)
            .andExpect(cookie().httpOnly("remember-me", true))
            .andExpect(cookie().secure("remember-me", secureCookies))
            .andExpect(cookie().maxAge("remember-me", 150))
            .andReturn().getResponse().getCookie("remember-me");
    }

    @Test
    void uncheckedLoginDoesNotIssueARememberMeCookie() throws Exception {
        login(false).andExpect(cookie().doesNotExist("remember-me"));
    }

    @Test
    void cookieAloneRestoresARegisteredSessionAndLogoutClearsTheCookie() throws Exception {
        Cookie rememberMe = loginWithRememberMe();
        // Discard the login session. Send only the cookie, as after a browser restart.
        var result = mockMvc.perform(get("/v2/user/me/session").cookie(rememberMe))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.username").value(username))
            .andReturn();
        MockHttpSession restored = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(restored);
        assertNotNull(sessions.getSessionInformation(restored.getId()));

        mockMvc.perform(get("/v2/user/auth").session(restored))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.username").value(username));
        mockMvc.perform(post("/logout").session(restored).cookie(rememberMe))
            .andExpect(status().isOk())
            .andExpect(cookie().maxAge("remember-me", 0));
    }

    @Test
    void disablingLoginInvalidatesAnIssuedCookie() throws Exception {
        Cookie rememberMe = loginWithRememberMe();
        jdbc.update("UPDATE \"user\" SET login_enabled = false WHERE username = ?", username);
        entityManager.clear(); // The password login loaded this user in the same test transaction.
        mockMvc.perform(get("/v2/user/me/session").cookie(rememberMe))
            .andExpect(status().isUnauthorized())
            .andExpect(cookie().maxAge("remember-me", 0));
    }

    @Test
    void rememberMeCannotReplaceAPersonalOrAgentKey() throws Exception {
        Cookie rememberMe = loginWithRememberMe();
        mockMvc.perform(post("/v2/scoring/history").cookie(rememberMe))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/v2/scoring/agent/assignment").cookie(rememberMe))
            .andExpect(status().isUnauthorized());
    }
}
