package com.arbitaja.backend.pam.adapter.in.web.access;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.request.CreateRoleRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.RoleAssignmentRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0038: nobody lifts the conflict of interest by editing their own email, or acts against a stronger user
 * by removing their roles or revoking their keys. The setup runs as {@code admin}, who holds every key.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class AccessSidestepE2ETests extends PamWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    // --- Own email ---

    @Test
    void yourOwnEmailCantChangeWhileAnUnlinkedCompetitorHasIt() throws Exception {
        CreatedUser judge = createUserThroughApi("coi_judge");
        int competition = fixture.competition("Coi email");
        createCompetitor(judge.request().getEmail(), competition, "Judge Competing");

        updateProfile(judge, unique("escaped") + "@example.com", "Renamed", user(judge.username()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Your email is the email of competitor 'Judge Competing' in '"
                + competitionName(competition) + "'. Ask someone who manages competitors to link you to the competitor,"
                + " or someone who manages users to change your email."));
        assertEquals(judge.request().getEmail(), emailOf(judge.id()));

        // The other fields still save while the email stays (a different case is the same email).
        updateProfile(judge, judge.request().getEmail().toUpperCase(), "Renamed", user(judge.username()))
            .andExpect(status().isOk());
        assertEquals("Renamed", jdbc.queryForObject("""
            SELECT pd.full_name FROM "user" u JOIN personal_data pd ON pd.id = u.personal_data_id WHERE u.id = ?""",
            String.class, judge.id()));
    }

    @Test
    void yourOwnEmailChangesWhenNoCompetitorHasItAndTheChangeIsAudited() throws Exception {
        CreatedUser person = createUserThroughApi("free_email");
        String newEmail = unique("new") + "@example.com";

        updateProfile(person, newEmail, "Free", user(person.username())).andExpect(status().isOk());

        assertEquals(newEmail, emailOf(person.id()));
        mockMvc.perform(get("/v2/audit-events").param("action", "USER_EMAIL_CHANGED")
                .param("target_user_id", String.valueOf(person.id())))
            .andExpect(jsonPath("$.content[0].details.old_email").value(person.request().getEmail()))
            .andExpect(jsonPath("$.content[0].details.email").value(newEmail));
    }

    @Test
    void someoneWhoManagesUsersCanChangeTheMatchingEmail() throws Exception {
        CreatedUser judge = createUserThroughApi("coi_fixed");
        createCompetitor(judge.request().getEmail(), fixture.competition("Coi fixed"), "Judge Fixed");
        String newEmail = unique("fixed") + "@example.com";

        updateProfile(judge, newEmail, "Fixed", user("admin")).andExpect(status().isOk());

        assertEquals(newEmail, emailOf(judge.id()));
    }

    // --- Removing roles ---

    @Test
    void removingAStrongerUsersRoleNeedsItsKeys() throws Exception {
        CreatedUser clerk = userWithNewRole("clerk", "ASSIGN_ROLES");
        CreatedUser strong = createUserThroughApi("strong");
        int admin = roleJpaRepository.findByName("admin").orElseThrow().getId();
        assign(strong.id(), admin);
        List<Integer> withoutAdmin = globalRolesOf(strong.id()).stream().filter(id -> id != admin).toList();

        mockMvc.perform(put("/v2/user/{id}/roles", strong.id()).with(user(clerk.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("roleIds", withoutAdmin))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value(containsString(
                "You can't remove role 'admin' from '" + strong.username() + "'")))
            .andExpect(jsonPath("$.message").value(containsString("MANAGE_USERS")));

        assertTrue(globalRolesOf(strong.id()).contains(admin));
    }

    @Test
    void removingARoleWhoseKeysYouHoldStillWorks() throws Exception {
        CreatedUser clerk = createUserThroughApi("clerk_ok");
        int clerkRole = createRoleWith("clerk_ok", "ASSIGN_ROLES");
        assign(clerk.id(), clerkRole);
        CreatedUser other = createUserThroughApi("other_clerk");
        assign(other.id(), clerkRole);
        List<Integer> withoutClerk = globalRolesOf(other.id()).stream().filter(id -> id != clerkRole).toList();

        mockMvc.perform(put("/v2/user/{id}/roles", other.id()).with(user(clerk.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("roleIds", withoutClerk))))
            .andExpect(status().isOk());

        assertTrue(!globalRolesOf(other.id()).contains(clerkRole));
    }

    // --- Revoking someone else's key ---

    @Test
    void revokingAStrongerUsersKeyNeedsTheirKeys() throws Exception {
        CreatedUser keyAdmin = userWithNewRole("key_admin", "MANAGE_API_KEYS");
        CreatedUser strong = createUserThroughApi("key_owner");
        assign(strong.id(), roleJpaRepository.findByName("admin").orElseThrow().getId());
        int keyId = createKeyFor(strong.id());

        mockMvc.perform(delete("/v2/user/{userId}/api-keys/{id}", strong.id(), keyId).with(user(keyAdmin.username())))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value(containsString(
                "You can't revoke a key of '" + strong.username() + "'")));

        assertNull(revokedAt(keyId));
    }

    @Test
    void revokingTheKeyOfSomeoneYouOutrankWorks() throws Exception {
        CreatedUser scorer = createUserThroughApi("weak_owner");
        assign(scorer.id(), roleJpaRepository.findByName("scorer").orElseThrow().getId());
        int keyId = createKeyFor(scorer.id());

        mockMvc.perform(delete("/v2/user/{userId}/api-keys/{id}", scorer.id(), keyId)).andExpect(status().isOk());

        assertNotNull(revokedAt(keyId));
    }

    private ResultActions updateProfile(CreatedUser person, String email, String fullName, RequestPostProcessor as)
        throws Exception {
        return mockMvc.perform(put("/v2/user/{id}", person.id()).with(as)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.createObjectNode()
                .put("username", person.username())
                .put("full_name", fullName)
                .put("email", email)
                .put("school_id", person.request().getSchoolId())
                .toString()));
    }

    private void createCompetitor(String email, int competitionId, String fullName) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("alias", unique("alias"));
        body.put("public_display_name_type", 1);
        body.put("full_name", fullName);
        body.put("email", email);
        body.put("school_id", fixture.school());
        body.put("competition_id", competitionId);
        mockMvc.perform(post("/v2/competitor")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated());
    }

    private CreatedUser userWithNewRole(String prefix, String key) throws Exception {
        CreatedUser created = createUserThroughApi(prefix);
        assign(created.id(), createRoleWith(prefix, key));
        return created;
    }

    private int createRoleWith(String name, String key) throws Exception {
        String role = mockMvc.perform(post("/v2/roles/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                    new CreateRoleRequest(unique(name), "only " + key, List.of(permissionIdByKey(key))))))
            .andExpect(status().is2xxSuccessful())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(role).get("id").asInt();
    }

    private void assign(int userId, int roleId) throws Exception {
        mockMvc.perform(post("/v2/user/{id}/roles", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RoleAssignmentRequest(roleId, null))))
            .andExpect(status().isOk());
    }

    private int createKeyFor(int userId) throws Exception {
        String created = mockMvc.perform(post("/v2/user/{id}/api-keys", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"script\"}"))
            .andExpect(status().is2xxSuccessful())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(created).get("key").get("id").asInt();
    }

    private List<Integer> globalRolesOf(int userId) {
        return jdbc.queryForList("SELECT role_id FROM user_role WHERE user_id = ? AND competition_id IS NULL ORDER BY role_id",
            Integer.class, userId);
    }

    private Object revokedAt(int keyId) {
        return jdbc.queryForObject("SELECT revoked_at FROM api_key WHERE id = ?", Object.class, keyId);
    }

    private String emailOf(int userId) {
        return jdbc.queryForObject("""
            SELECT pd.email FROM "user" u JOIN personal_data pd ON pd.id = u.personal_data_id WHERE u.id = ?""",
            String.class, userId);
    }

    private String competitionName(int competitionId) {
        return jdbc.queryForObject("SELECT name FROM competition WHERE id = ?", String.class, competitionId);
    }
}
