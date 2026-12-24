package com.arbitaja.backend.common.security;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Spec 0018: repeated wrong passwords get 429 through the real security filter chain. */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class LoginThrottleE2ETests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder encoder;

    private ResultActions login(String username, String password, String address) throws Exception {
        return mockMvc.perform(post("/login-user")
            .param("username", username)
            .param("password", password)
            .with(request -> {
                request.setRemoteAddr(address);
                return request;
            }));
    }

    @Test
    void theSixthWrongPasswordGets429AndOtherAddressesStillLogIn() throws Exception {
        // A fresh address per run: the throttle lives as long as the shared test context.
        String address = "10.77." + (int) (Math.random() * 250) + "." + (int) (Math.random() * 250);
        String username = E2EFixture.unique("throttle");
        String password = UUID.randomUUID().toString();
        jdbc.update("""
            INSERT INTO "user" (username, salted_password, login_enabled) VALUES (?, ?, true)
            """, username, encoder.encode(password));
        for (int i = 0; i < 5; i++) {
            login(username, "wrong-" + UUID.randomUUID(), address).andExpect(status().isUnauthorized());
        }

        login(username, password, address)
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists("Retry-After"))
            .andExpect(jsonPath("$.message").value(startsWith("Too many failed logins.")));

        login(username, password, "10.78.0.1").andExpect(status().isOk());
    }
}
