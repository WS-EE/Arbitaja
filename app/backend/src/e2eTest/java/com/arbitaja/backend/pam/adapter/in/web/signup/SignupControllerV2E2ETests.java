package com.arbitaja.backend.pam.adapter.in.web.signup;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import com.arbitaja.backend.pam.adapter.in.web.signup.dto.request.SignupRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class SignupControllerV2E2ETests extends PamWebE2EBase {

    @Test
    void signupUserEndpointSuccess() throws Exception {
        SignupRequest request = SignupRequest.builder()
            .username(unique("signup"))
            .password("signup12")
            .fullName("Signup User")
            .email(unique("signup") + "@example.com")
            .schoolId(fixture.school())
            .build();

        String response = mockMvc.perform(post("/v2/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(signupPayloadJson(
                    request.getUsername(),
                    request.getPassword(),
                    request.getFullName(),
                    request.getEmail(),
                    request.getSchoolId()
                )))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.userId").isNumber())
            .andExpect(jsonPath("$.username").value(request.getUsername()))
            .andReturn()
            .getResponse()
            .getContentAsString();

        int signupId = objectMapper.readTree(response).get("userId").asInt();
        assertTrue(signupUserJpaRepository.findById(signupId).isPresent());
    }

    @Test
    void signupRefusesSevenCharacters() throws Exception {
        mockMvc.perform(post("/v2/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(signupPayloadJson(unique("signup"), "1234567", "Signup User",
                    unique("signup") + "@example.com", fixture.school())))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("The new password must be at least 8 characters long"));
    }

    @Test
    @WithMockUser(username = "admin")
    void approveSignupEndpointSuccess() throws Exception {
        CreatedSignup signup = createSignupThroughApi("approve");

        mockMvc.perform(post("/v2/signup/signup/{id}/approve", signup.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(signup.request())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("Signup approved successfully"));
    }

    @Test
    @WithMockUser(username = "admin")
    void declineSignupEndpointSuccess() throws Exception {
        CreatedSignup signup = createSignupThroughApi("decline");

        mockMvc.perform(delete("/v2/signup/signup/{id}", signup.id()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("Signup declined successfully"));
    }

    @Test
    @WithMockUser(username = "admin")
    void getAllSignupUsersEndpointSuccess() throws Exception {
        CreatedSignup signup = createSignupThroughApi("all");

        mockMvc.perform(get("/v2/signup/signup"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[?(@.userId==%s)]", signup.id()).exists());
    }

    @Autowired
    private JdbcTemplate jdbc;

    private static final String TAKEN = "User with username already exists: ";

    @Test
    @WithMockUser(username = "admin")
    void aPendingSignupsNameIsTakenEverywhere() throws Exception {
        CreatedSignup pending = createSignupThroughApi("pending");
        String name = pending.request().getUsername();

        mockMvc.perform(post("/v2/signup").contentType(MediaType.APPLICATION_JSON)
                .content(signupPayloadJson(name, "signup123", "Again", unique("again") + "@example.com", fixture.school())))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(TAKEN + name));
        mockMvc.perform(post("/v2/user/create").contentType(MediaType.APPLICATION_JSON)
                .content(signupPayloadJson(name, "signup123", "Direct", unique("direct") + "@example.com", fixture.school())))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(TAKEN + name));

        CreatedUser user = createUserThroughApi("renamed");
        mockMvc.perform(put("/v2/user/{id}", user.id()).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("username", name, "full_name", "Renamed",
                    "email", user.request().getEmail()))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(TAKEN + name));

        // Approving under a name another signup or a user has is refused; under its own name it works.
        CreatedSignup other = createSignupThroughApi("other");
        mockMvc.perform(post("/v2/signup/signup/{id}/approve", other.id()).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("username", name))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(TAKEN + name));
        mockMvc.perform(post("/v2/signup/signup/{id}/approve", other.id()).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("username", user.username()))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(TAKEN + user.username()));
        mockMvc.perform(post("/v2/signup/signup/{id}/approve", pending.id()).contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin")
    void creatingAUserWithAnUnknownSchoolIs404() throws Exception {
        mockMvc.perform(post("/v2/user/create").contentType(MediaType.APPLICATION_JSON)
                .content(signupPayloadJson(unique("noschool"), "signup123", "No School", unique("ns") + "@example.com",
                    com.arbitaja.backend.common.E2EFixture.MISSING_ID)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("School not found with id: " + com.arbitaja.backend.common.E2EFixture.MISSING_ID));
    }

    @Test
    @WithMockUser(username = "admin")
    void decliningASignupIsAudited() throws Exception {
        CreatedSignup signup = createSignupThroughApi("declined");

        mockMvc.perform(delete("/v2/signup/signup/{id}", signup.id())).andExpect(status().isOk());

        assertEquals(1, jdbc.queryForObject("""
            SELECT COUNT(*) FROM audit_event WHERE action = 'SIGNUP_DECLINED'
              AND details ->> 'username' = ? AND details ->> 'email' = ?""", Integer.class,
            signup.request().getUsername(), signup.request().getEmail()));
    }
}
