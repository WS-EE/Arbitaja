package com.arbitaja.backend.pam.adapter.in.web.access;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0005 phase 4: role assignments limited to one competition, the judge and organiser roles,
 * and the conflict-of-interest rule.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class CompetitionScopeE2ETests extends PamWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Test
    void migrationAddsJudgeAndOrganiserAsCompetitionRoles() {
        List<Map<String, Object>> roles = jdbc.queryForList(
            "SELECT name, assignable_scope, is_system FROM role WHERE name IN ('judge', 'organiser') ORDER BY name");
        assertEquals(2, roles.size());
        roles.forEach(role -> {
            assertEquals("competition", role.get("assignable_scope"));
            assertEquals(false, role.get("is_system"));
        });
        List<String> judge = jdbc.queryForList("""
            SELECT p.key FROM role_permission rp JOIN role r ON r.id = rp.role_id JOIN permission p ON p.id = rp.permission_id
            WHERE r.name = 'judge' ORDER BY p.key""", String.class);
        // Phase 5 replaced judge's copy of RECORD_SCORING_RESULTS with inheriting scorer (RoleHierarchyE2ETests);
        // specs 0023 and 0024 added the history and checks keys.
        assertEquals(List.of("EDIT_SCORING_HISTORY", "VIEW_SCORING_CHECKS", "VIEW_SCORING_HISTORY",
            "VIEW_UNPUBLISHED_RESULTS"), judge);
    }

    @Test
    void theDatabaseRefusesAGlobalJudge() {
        int userId = fixture.noRolesUser();
        assertThrows(DataAccessException.class, () -> jdbc.update(
            "INSERT INTO user_role (user_id, role_id) VALUES (?, ?)", userId, roleId("judge")));
    }

    @Test
    void theDatabaseRefusesANonScopablePermissionOnACompetitionRole() {
        assertThrows(DataAccessException.class, () -> jdbc.update(
            "INSERT INTO role_permission (role_id, permission_id) VALUES (?, ?)",
            roleId("judge"), permissionIdByKey("MANAGE_USERS")));
    }

    @Test
    @WithMockUser(username = "admin")
    void aJudgeIsAJudgeOnlyInTheirCompetition() throws Exception {
        int a = createCompetition("Scope A");
        int b = createCompetition("Scope B");
        CreatedUser judge = createUserThroughApi("judge");

        addRole(judge.id(), roleId("judge"), a)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roles[*].name").value(hasItem("judge")));

        mockMvc.perform(get("/v2/user/{id}/roles", judge.id()))
            .andExpect(jsonPath("$[?(@.role_name == 'judge')].competition_id").value(hasItem(a)))
            .andExpect(jsonPath("$[?(@.role_name == 'judge')].competition_name").value(hasItem(containsString("Scope A"))));
        mockMvc.perform(get("/v2/user/{id}/permissions", judge.id()).param("competition_id", String.valueOf(a)))
            .andExpect(jsonPath("$[*].key").value(hasItem("RECORD_SCORING_RESULTS")));
        mockMvc.perform(get("/v2/user/{id}/permissions", judge.id()).param("competition_id", String.valueOf(b)))
            .andExpect(jsonPath("$[*].key").value(not(hasItem("RECORD_SCORING_RESULTS"))));
        mockMvc.perform(get("/v2/user/{id}/permissions", judge.id()))
            .andExpect(jsonPath("$[*].key").value(not(hasItem("RECORD_SCORING_RESULTS"))));

        // Unpublished results: visible in A through the scoped role, refused in B.
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/criteria", a).with(user(judge.username())))
            .andExpect(status().isOk());
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/criteria", b).with(user(judge.username())))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/v2/user/me/session").with(user(judge.username())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.username").value(judge.username()))
            .andExpect(jsonPath("$.permissions").value(not(hasItem("RECORD_SCORING_RESULTS"))))
            .andExpect(jsonPath("$.competition_permissions['" + a + "']").value(hasItem("RECORD_SCORING_RESULTS")))
            .andExpect(jsonPath("$.competition_permissions['" + b + "']").doesNotExist());

        mockMvc.perform(get("/v2/audit-events")
                .param("action", "ROLE_ASSIGNED")
                .param("target_user_id", String.valueOf(judge.id())))
            .andExpect(jsonPath("$.content[0].competition_id").value(a));
    }

    @Test
    @WithMockUser(username = "admin")
    void anOrganiserEditsOnlyTheirCompetition() throws Exception {
        int a = createCompetition("Org A");
        int b = createCompetition("Org B");
        CreatedUser organiser = createUserThroughApi("organiser");
        addRole(organiser.id(), roleId("organiser"), a).andExpect(status().isOk());

        mockMvc.perform(put("/v2/competition/{id}", a).with(user(organiser.username()))
                .contentType(MediaType.APPLICATION_JSON).content(competitionJson("Org A renamed")))
            .andExpect(status().isOk());
        mockMvc.perform(put("/v2/competition/{id}", b).with(user(organiser.username()))
                .contentType(MediaType.APPLICATION_JSON).content(competitionJson("Org B renamed")))
            .andExpect(status().isForbidden());
        // Creating a competition is a global operation.
        mockMvc.perform(post("/v2/competition").with(user(organiser.username()))
                .contentType(MediaType.APPLICATION_JSON).content(competitionJson("Org C")))
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin")
    void scopeRulesRefuseWrongAssignments() throws Exception {
        int a = createCompetition("Rules A");
        CreatedUser alice = createUserThroughApi("scope");

        // judge only in a competition, admin only globally, and the competition must exist.
        mockMvc.perform(put("/v2/user/{id}/roles", alice.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("roleIds", List.of(roleId("user"), roleId("judge"))))))
            .andExpect(status().isBadRequest());
        addRole(alice.id(), roleId("admin"), a).andExpect(status().isBadRequest());
        addRole(alice.id(), roleId("judge"), 999_999).andExpect(status().isNotFound());

        // The replacing form keeps both a global and a scoped assignment.
        String body = objectMapper.writeValueAsString(Map.of("assignments", List.of(
            Map.of("role_id", roleId("user")),
            Map.of("role_id", roleId("judge"), "competition_id", a))));
        mockMvc.perform(put("/v2/user/{id}/roles", alice.id()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk());
        mockMvc.perform(get("/v2/user/{id}/roles", alice.id()))
            .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    @WithMockUser(username = "admin")
    void aCompetitorCannotJudgeTheirOwnCompetition() throws Exception {
        int a = createCompetition("Conflict A");
        CreatedUser competitor = createUserThroughApi("conflict");
        enrolAsCompetitor(competitor.id(), a);

        addRole(competitor.id(), roleId("judge"), a)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("Conflict A")));

        // Even a global admin role gives no scoring rights where the user competes.
        mockMvc.perform(put("/v2/user/{id}/roles", competitor.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("roleIds", List.of(roleId("admin"))))))
            .andExpect(status().isOk());
        mockMvc.perform(get("/v2/user/{id}/permissions", competitor.id()).param("competition_id", String.valueOf(a)))
            .andExpect(jsonPath("$[*].key").value(not(hasItem("RECORD_SCORING_RESULTS"))))
            .andExpect(jsonPath("$[*].key").value(not(hasItem("VIEW_UNPUBLISHED_RESULTS"))))
            .andExpect(jsonPath("$[*].key").value(hasItem("MANAGE_USERS")));
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/criteria", a).with(user(competitor.username())))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/v2/user/me/session").with(user(competitor.username())))
            .andExpect(jsonPath("$.permissions").value(hasItem("RECORD_SCORING_RESULTS")))
            .andExpect(jsonPath("$.competition_permissions['" + a + "']").value(not(hasItem("RECORD_SCORING_RESULTS"))));

        // No API key for their own competition either.
        mockMvc.perform(post("/v2/user/me/api-keys").with(user(competitor.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "own", "competition_id", a))))
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin")
    void aCompetitionWithRoleAssignmentsCannotBeDeleted() throws Exception {
        int a = createCompetition("Delete A");
        CreatedUser judge = createUserThroughApi("deljudge");
        addRole(judge.id(), roleId("judge"), a).andExpect(status().isOk());

        mockMvc.perform(delete("/v2/competition/{id}", a))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("role assignments")));
    }

    @Test
    @WithMockUser(username = "admin")
    void savingAUserKeepsEveryAssignmentAsItWas() throws Exception {
        int a = createCompetition("Keep A");
        int b = createCompetition("Keep B");
        CreatedUser judge = createUserThroughApi("keep");
        addRole(judge.id(), roleId("judge"), a).andExpect(status().isOk());
        addRole(judge.id(), roleId("judge"), b).andExpect(status().isOk());
        entityManager.flush();
        List<Map<String, Object>> before = assignmentRows(judge.id());
        assertEquals(3, before.size()); // user (global), judge in A, judge in B

        mockMvc.perform(put("/v2/user/{id}", judge.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "username", judge.username(), "full_name", "Renamed Judge",
                    "email", judge.username() + "@example.com", "school_id", fixture.school()))))
            .andExpect(status().isOk());
        mockMvc.perform(put("/v2/user/change-password/{id}", judge.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new com.arbitaja.backend.pam.adapter.in.web.user.dto.request.ChangePasswordRequest(judge.password(), "AnotherPass123!"))))
            .andExpect(status().isOk());
        entityManager.flush();

        assertEquals(before, assignmentRows(judge.id()));
    }

    private List<Map<String, Object>> assignmentRows(int userId) {
        return jdbc.queryForList("""
            SELECT id, role_id, competition_id, granted_by_user_id, created_at FROM user_role
            WHERE user_id = ? ORDER BY id""", userId);
    }

    private ResultActions addRole(int userId, int roleId, int competitionId) throws Exception {
        return mockMvc.perform(post("/v2/user/{id}/roles", userId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("role_id", roleId, "competition_id", competitionId))));
    }

    private int roleId(String name) {
        return roleJpaRepository.findByName(name).orElseThrow().getId();
    }

    private int createCompetition(String name) {
        return jdbc.queryForObject("""
            INSERT INTO competition (name, start_time, end_time, publish_scores)
            VALUES (?, now() - interval '1 day', now() + interval '1 day', false) RETURNING id""",
            Integer.class, unique(name));
    }

    private void enrolAsCompetitor(int userId, int competitionId) {
        // Spec 0034: a competitor linked to the user, with its own copy of the user's data.
        Integer personalDataId = jdbc.queryForObject("""
            INSERT INTO personal_data (full_name, email, school_id, created_at)
            SELECT pd.full_name, pd.email, pd.school_id, now() FROM "user" u
            JOIN personal_data pd ON pd.id = u.personal_data_id WHERE u.id = ? RETURNING id""", Integer.class, userId);
        Integer competitorId = jdbc.queryForObject(
            "INSERT INTO competitor (public_display_name_type, personal_data_id, user_id) VALUES (1, ?, ?) RETURNING id",
            Integer.class, personalDataId, userId);
        jdbc.update("INSERT INTO competitor_competition (competitor_id, competition_id) VALUES (?, ?)",
            competitorId, competitionId);
    }

    private String competitionJson(String name) {
        return objectMapper.createObjectNode()
            .put("name", unique(name))
            .put("start_time", System.currentTimeMillis() - 86_400_000L)
            .put("end_time", System.currentTimeMillis() + 86_400_000L)
            .put("organizer_id", userJpaRepository.findByUsername("admin").orElseThrow().getId())
            .toString();
    }
}
