package com.arbitaja.backend.pam.adapter.in.web.role;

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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Spec 0005 phase 5: senior roles have their juniors' permissions; the hierarchy stays acyclic. */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class RoleHierarchyE2ETests extends PamWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void migrationSeedsTheHierarchyAndDropsCopiedKeys() {
        List<String> pairs = jdbc.queryForList("""
            SELECT s.name || '>' || j.name FROM role_hierarchy rh
            JOIN role s ON s.id = rh.senior_role_id JOIN role j ON j.id = rh.junior_role_id""", String.class);
        assertTrue(pairs.containsAll(List.of("judge>scorer", "judge>user", "organiser>user", "admin>organiser", "admin>user")),
            pairs.toString());
        // Spec 0024: organiser no longer inherits judge, so it can't record or correct scores.
        assertFalse(pairs.contains("organiser>judge"), pairs.toString());
        assertEquals(List.of("EDIT_SCORING_HISTORY", "VIEW_SCORING_CHECKS", "VIEW_SCORING_HISTORY",
            "VIEW_UNPUBLISHED_RESULTS"), keysOf("judge"));
        assertEquals(List.of("ACCESS_COMPETITION_ADMIN", "ARCHIVE_COMPETITIONS", "MANAGE_COMPETITIONS", "MANAGE_SCORING_AGENTS", "MANAGE_SCORING_CHECKS",
            "VIEW_SCORING_CHECKS", "VIEW_SCORING_HISTORY", "VIEW_UNPUBLISHED_RESULTS"), keysOf("organiser"));
        assertEquals("any", jdbc.queryForObject("SELECT assignable_scope FROM role WHERE name = 'scorer'", String.class));
    }

    @Test
    void theDatabaseRefusesACycle() {
        assertThrows(DataAccessException.class, () -> jdbc.update(
            "INSERT INTO role_hierarchy (senior_role_id, junior_role_id) VALUES (?, ?)", roleId("scorer"), roleId("judge")));
    }

    @Test
    @WithMockUser(username = "admin")
    void aSeniorRoleHasItsJuniorsPermissionsInTheSameScope() throws Exception {
        int competition = jdbc.queryForObject("""
            INSERT INTO competition (name, start_time, end_time, publish_scores)
            VALUES (?, now() - interval '1 day', now() + interval '1 day', false) RETURNING id""",
            Integer.class, unique("Hierarchy"));
        CreatedUser judge = createUserThroughApi("hierjudge");
        mockMvc.perform(post("/v2/user/{id}/roles", judge.id()).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("role_id", roleId("judge"), "competition_id", competition))))
            .andExpect(status().isOk());

        // judge > scorer: recording comes from scorer, one level down, only in that competition.
        mockMvc.perform(get("/v2/user/{id}/permissions", judge.id()).param("competition_id", String.valueOf(competition)))
            .andExpect(jsonPath("$[*].key").value(hasItem("RECORD_SCORING_RESULTS")))
            .andExpect(jsonPath("$[*].key").value(hasItem("VIEW_UNPUBLISHED_RESULTS")));
        mockMvc.perform(get("/v2/user/{id}/permissions", judge.id()))
            .andExpect(jsonPath("$[*].key").value(not(hasItem("RECORD_SCORING_RESULTS"))));

        mockMvc.perform(get("/v2/user/{id}/roles", judge.id()).param("inherited", "true"))
            .andExpect(jsonPath("$[?(@.role_name == 'scorer')].inherited_from").value(hasItem("judge")))
            .andExpect(jsonPath("$[?(@.role_name == 'scorer')].competition_id").value(hasItem(competition)));
        mockMvc.perform(get("/v2/roles/{id}/users", roleId("scorer")).param("inherited", "true"))
            .andExpect(jsonPath("$[*].username").value(hasItem(judge.username())));
        mockMvc.perform(get("/v2/roles/{id}/permissions", roleId("judge")).param("inherited", "true"))
            .andExpect(jsonPath("$[*].key").value(hasItem("RECORD_SCORING_RESULTS")));
        mockMvc.perform(get("/v2/roles/{id}/permissions", roleId("judge")))
            .andExpect(jsonPath("$[*].key").value(not(hasItem("RECORD_SCORING_RESULTS"))));
    }

    @Test
    @WithMockUser(username = "admin")
    void editingTheHierarchyFollowsTheRules() throws Exception {
        int helper = createRole("helper", "VIEW_USERS");

        setJuniors(helper, roleId("judge"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.juniors[0].name").value("judge"));
        mockMvc.perform(get("/v2/roles/{id}/hierarchy", roleId("judge")))
            .andExpect(jsonPath("$.seniors[*].name").value(hasItem(containsString("helper"))));

        setJuniors(helper, helper).andExpect(status().isBadRequest());
        setJuniors(roleId("scorer"), helper).andExpect(status().isConflict());               // scorer < judge < helper
        setJuniors(helper, roleId("judge"), roleId("scorer")).andExpect(status().isConflict()); // implied through judge

        mockMvc.perform(get("/v2/audit-events").param("action", "ROLE_INHERITANCE_ADDED").param("role_id", String.valueOf(helper)))
            .andExpect(jsonPath("$.content[0].details.junior_role_name").value("judge"));

        // A role another role inherits can't be deleted.
        mockMvc.perform(delete("/v2/roles/{id}", roleId("judge")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("inherited by")));
    }

    @Test
    @WithMockUser(username = "admin")
    void nobodyMakesARoleInheritPermissionsTheyLack() throws Exception {
        int manager = createRole("rolemanager", "MANAGE_ROLES", "VIEW_ROLES");
        CreatedUser bob = createUserThroughApi("rolemgr");
        mockMvc.perform(put("/v2/user/{id}/roles", bob.id()).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("roleIds", List.of(manager, roleId("user"))))))
            .andExpect(status().isOk());
        int target = createRole("target", "VIEW_USERS");

        mockMvc.perform(put("/v2/roles/{id}/juniors", target).with(user(bob.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("junior_role_ids", List.of(roleId("admin"))))))
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin")
    void theProfileListsGlobalEffectiveKeysAndEachRoleOnce() throws Exception {
        int a = competition("Profile A");
        int b = competition("Profile B");
        int lead = createRole("lead", "VIEW_USERS");
        setJuniors(lead, roleId("scorer")).andExpect(status().isOk());
        CreatedUser carol = createUserThroughApi("profile");
        mockMvc.perform(put("/v2/user/{id}/roles", carol.id()).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("assignments", List.of(
                    Map.of("role_id", roleId("user")), Map.of("role_id", lead),
                    Map.of("role_id", roleId("judge"), "competition_id", a),
                    Map.of("role_id", roleId("judge"), "competition_id", b))))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roles.length()").value(3));

        // Inherited from scorer: counted. The judge's VIEW_UNPUBLISHED_RESULTS holds only in A and B: not counted.
        for (var request : List.of(get("/v2/user/{id}", carol.id()), get("/v2/user/auth").with(user(carol.username())))) {
            mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[?(@.name == 'judge')]").value(org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath("$.permissions").value(org.hamcrest.Matchers.containsInAnyOrder(
                    "VIEW_USERS", "RECORD_SCORING_RESULTS", "VIEW_COMPETITIONS", "VIEW_SCORING_RESULTS")));
        }
        mockMvc.perform(get("/v2/user").param("search", carol.username()))
            .andExpect(jsonPath("$.content[0].permissions").value(org.hamcrest.Matchers.hasItem("RECORD_SCORING_RESULTS")));
    }

    private int competition(String name) {
        return jdbc.queryForObject("""
            INSERT INTO competition (name, start_time, end_time, publish_scores)
            VALUES (?, now(), now() + interval '1 day', false) RETURNING id""", Integer.class, name + " " + unique("c"));
    }

    private ResultActions setJuniors(int roleId, Integer... juniors) throws Exception {
        return mockMvc.perform(put("/v2/roles/{id}/juniors", roleId).contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("junior_role_ids", List.of(juniors)))));
    }

    private List<String> keysOf(String role) {
        return jdbc.queryForList("""
            SELECT p.key FROM role_permission rp JOIN role r ON r.id = rp.role_id JOIN permission p ON p.id = rp.permission_id
            WHERE r.name = ? ORDER BY p.key""", String.class, role);
    }

    private int roleId(String name) {
        return roleJpaRepository.findByName(name).orElseThrow().getId();
    }

    private int createRole(String prefix, String... keys) throws Exception {
        List<Integer> ids = java.util.Arrays.stream(keys).map(this::permissionIdByKey).toList();
        String body = objectMapper.createObjectNode()
            .put("name", unique(prefix))
            .set("permissionIds", objectMapper.valueToTree(ids))
            .toString();
        String response = mockMvc.perform(post("/v2/roles/create").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asInt();
    }
}
