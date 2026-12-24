package com.arbitaja.backend.pam.adapter.in.web.user;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.request.CreateRoleRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.ChangePasswordRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.RoleAssignmentRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.UpdateUserRequest;
import com.arbitaja.backend.pam.adapter.out.persistence.entity.UserJpaEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0016: MANAGE_USERS alone must not let someone take over a user who holds more.
 * The manager here has a role with only MANAGE_USERS; the admin holds every key.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class UserTakeoverE2ETests extends PamWebE2EBase {

    private CreatedUser manager;
    private Integer adminId;

    @BeforeEach
    void createManagerWithOnlyManageUsers() throws Exception {
        manager = createUserThroughApi("manager");
        Integer manageUsers = permissionIdByKey("MANAGE_USERS");
        String role = mockMvc.perform(post("/v2/roles/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                    new CreateRoleRequest(unique("user_manager"), "only MANAGE_USERS", List.of(manageUsers)))))
            .andExpect(status().is2xxSuccessful())
            .andReturn().getResponse().getContentAsString();
        int roleId = objectMapper.readTree(role).get("id").asInt();
        mockMvc.perform(post("/v2/user/{id}/roles", manager.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RoleAssignmentRequest(roleId, null))))
            .andExpect(status().isOk());
        adminId = userJpaRepository.findByUsername("admin").orElseThrow().getId();
    }

    @Test
    void managerCannotResetTheAdminsPassword() throws Exception {
        String hashBefore = userJpaRepository.findById(adminId).orElseThrow().getSaltedPassword();

        mockMvc.perform(put("/v2/user/change-password/{id}", adminId).with(user(manager.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangePasswordRequest(null, "takeover123"))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value(containsString("they have permissions you don't hold")));

        assertTrue(userJpaRepository.findById(adminId).orElseThrow().getSaltedPassword().equals(hashBefore));
    }

    @Test
    void managerCannotRenameTheAdmin() throws Exception {
        UpdateUserRequest request = UpdateUserRequest.builder()
            .username("hijacked").fullName("Admin").email("admin@example.com").build();

        mockMvc.perform(put("/v2/user/{id}", adminId).with(user(manager.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isForbidden());

        assertTrue(userJpaRepository.findByUsername("admin").isPresent());
    }

    @Test
    void managerCannotDeleteTheAdmin() throws Exception {
        mockMvc.perform(delete("/v2/user/{id}", adminId).with(user(manager.username())))
            .andExpect(status().isForbidden());
    }

    @Test
    void managerCanStillResetAWeakerUsersPassword() throws Exception {
        CreatedUser weaker = createUserThroughApi("weaker");

        mockMvc.perform(put("/v2/user/change-password/{id}", weaker.id()).with(user(manager.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangePasswordRequest(null, "resetPassword1"))))
            .andExpect(status().isOk());

        UserJpaEntity changed = userJpaRepository.findById(weaker.id()).orElseThrow();
        assertTrue(passwordEncoder.matches("resetPassword1", changed.getSaltedPassword()));
    }

    @Test
    void changingYourOwnPasswordAlsoRequiresEightCharacters() throws Exception {
        CreatedUser owner = createUserThroughApi("owner");
        mockMvc.perform(put("/v2/user/change-password/{id}", owner.id()).with(user(owner.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangePasswordRequest(owner.password(), "1234567"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("at least 8")));
    }

    @Test
    void shortPasswordIsRefused() throws Exception {
        CreatedUser weaker = createUserThroughApi("short");

        mockMvc.perform(put("/v2/user/change-password/{id}", weaker.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ChangePasswordRequest(null, "1234567"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("at least 8")));
    }
}
