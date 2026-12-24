package com.arbitaja.backend.pam.adapter.in.web.user;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import com.arbitaja.backend.pam.adapter.in.web.signup.dto.request.SignupRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.ChangePasswordRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.OverwriteUserRolesRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.UpdateUserRequest;
import com.arbitaja.backend.pam.adapter.out.persistence.entity.UserJpaEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class UserControllerV2E2ETests extends PamWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Environment environment;

    @Test
    @WithMockUser(username = "admin")
    void createUserEndpointSuccess() throws Exception {
        SignupRequest request = SignupRequest.builder()
            .username(unique("create"))
            .password("pass1234")
            .fullName("Create User")
            .email(unique("create") + "@example.com")
            .schoolId(fixture.school())
            .build();

        mockMvc.perform(post("/v2/user/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content(signupPayloadJson(
                    request.getUsername(),
                    request.getPassword(),
                    request.getFullName(),
                    request.getEmail(),
                    request.getSchoolId()
                )))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.username").value(request.getUsername()))
            .andExpect(jsonPath("$.personal_data.full_name").value(request.getFullName()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v2/user/create", "/v2/user/admin-create"})
    @WithMockUser(username = "admin")
    void directCreationRefusesSevenCharacters(String path) throws Exception {
        mockMvc.perform(post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(signupPayloadJson(unique("create"), "1234567", "Create User",
                    unique("create") + "@example.com", fixture.school())))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("The new password must be at least 8 characters long"));
    }

    @Test
    @WithMockUser(username = "admin")
    void anExistingShortPasswordStillWorksAtLogin() throws Exception {
        CreatedUser created = createUserThroughApi("existing");
        UserJpaEntity account = userJpaRepository.findById(created.id()).orElseThrow();
        account.setSaltedPassword(passwordEncoder.encode("legacy"));
        userJpaRepository.saveAndFlush(account);

        mockMvc.perform(formLogin("/login-user").user(created.username()).password("legacy"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @WithMockUser(username = "admin")
    void savingAProfileWithoutASchoolIdKeepsTheCurrentSchool() throws Exception {
        CreatedUser created = createUserThroughApi("profile");
        UpdateUserRequest request = UpdateUserRequest.builder()
            .username(created.username()).fullName("New Name").email(created.request().getEmail()).build();

        mockMvc.perform(put("/v2/user/{id}", created.id()).with(user(created.username()))
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.personal_data.full_name").value("New Name"))
            .andExpect(jsonPath("$.personal_data.school.id").value(created.request().getSchoolId()));
    }

    @Test
    @WithMockUser(username = "admin")
    void getAllUsersEndpointSuccess() throws Exception {
        mockMvc.perform(get("/v2/user").param("search", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[?(@.username=='admin')]").isNotEmpty());
    }

    @Test
    @WithMockUser(username = "admin")
    void getUserByIdEndpointSuccess() throws Exception {
        Integer adminId = userJpaRepository.findByUsername("admin").orElseThrow().getId();

        mockMvc.perform(get("/v2/user/{id}", adminId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(adminId))
            .andExpect(jsonPath("$.username").value("admin"));
    }

    @Test
    @WithMockUser(username = "admin")
    void updateUserEndpointSuccess() throws Exception {
        CreatedUser created = createUserThroughApi("update");

        UpdateUserRequest request = UpdateUserRequest.builder()
            .username(unique("edited"))
            .fullName("Edited Name")
            .email(unique("edited") + "@example.com")
            .schoolId(fixture.school())
            .build();

        mockMvc.perform(put("/v2/user/{id}", created.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(created.id()))
            .andExpect(jsonPath("$.username").value(request.getUsername()))
            .andExpect(jsonPath("$.personal_data.email").value(request.getEmail()));
    }

    @Test
    @WithMockUser(username = "admin")
    void overwriteUserRolesEndpointSuccess() throws Exception {
        CreatedUser created = createUserThroughApi("roles");
        Integer adminRoleId = roleJpaRepository.findByName("admin").orElseThrow().getId();

        mockMvc.perform(put("/v2/user/{id}/roles", created.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new OverwriteUserRolesRequest(List.of(adminRoleId)))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(created.id()));

        UserJpaEntity updated = userJpaRepository.findById(created.id()).orElseThrow();
        boolean hasAdminRole = updated.getUserRoles().stream()
            .anyMatch(userRole -> "admin".equals(userRole.getRole().getName()));
        assertTrue(hasAdminRole);
    }

    @Test
    @WithMockUser(username = "admin")
    void deleteUserEndpointSuccess() throws Exception {
        CreatedUser created = createUserThroughApi("delete");

        mockMvc.perform(delete("/v2/user/{id}", created.id()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("User deleted successfully"));

        assertTrue(userJpaRepository.findById(created.id()).isEmpty());
    }

    @Test
    @WithMockUser(username = "admin")
    void getUserAuthEndpointSuccess() throws Exception {
        mockMvc.perform(get("/v2/user/auth"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.username").value("admin"));
    }

    @Test
    @WithMockUser(username = "admin")
    void changePasswordEndpointSuccess() throws Exception {
        CreatedUser created = createUserThroughApi("pwd");
        ChangePasswordRequest request = new ChangePasswordRequest(created.password(), "newPassword456");

        mockMvc.perform(put("/v2/user/change-password/{id}", created.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("Password changed successfully"));

        UserJpaEntity changed = userJpaRepository.findById(created.id()).orElseThrow();
        assertTrue(passwordEncoder.matches("newPassword456", changed.getSaltedPassword()));
    }

    @Test
    @WithMockUser(username = "admin")
    void deletingTheOrganizerOfADeletedCompetitionNamesItAsDeleted() throws Exception {
        CreatedUser created = createUserThroughApi("organizer");
        String name = unique("deleted_comp");
        int competitionId = fixture.competition(name);
        jdbc.update("UPDATE competition SET organizer_id = ?, archived_at = TIMESTAMPTZ '2026-01-10 12:00:00+00', "
            + "deleted_at = TIMESTAMPTZ '2026-01-10 12:00:00+00' "
            + "WHERE id = ?", created.id(), competitionId);
        String purgeDay = LocalDate.of(2026, 1, 10)
            .plusDays(environment.getProperty("app.deleted-data.retention-days", Integer.class, 90)).toString();

        mockMvc.perform(delete("/v2/user/{id}", created.id()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("User '" + created.username()
                + "' is the organizer of the deleted competition '" + name + "'. It is removed by the purge on "
                + purgeDay + ", or restore it and choose another organizer."));
    }
}
