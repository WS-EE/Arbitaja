package com.arbitaja.backend.pam.adapter.in.web.sod;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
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

/** Spec 0005 phase 6: static and dynamic separation of duties, and switching roles in a session. */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class SeparationOfDutiesE2ETests extends PamWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private DataSource dataSource;

    @Test
    void migrationGrantsTheKeyToAdminAndSeedsNoSets() throws Exception {
        assertEquals(1, jdbc.queryForObject("""
            SELECT COUNT(*) FROM role_permission rp JOIN role r ON r.id = rp.role_id JOIN permission p ON p.id = rp.permission_id
            WHERE r.name = 'admin' AND p.key = 'MANAGE_SOD_CONSTRAINTS'""", Integer.class));
        // No changelog inserts a set. Counting rows would also count sets someone else saved in this database.
        Resource[] changelogs = new PathMatchingResourcePatternResolver().getResources("classpath*:db.changelog/**/*.xml");
        assertTrue(changelogs.length > 1, "no Liquibase changelogs found");
        for (Resource changelog : changelogs) {
            String xml = changelog.getContentAsString(StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
            assertFalse(xml.matches("(?s).*(<insert\\s+tablename=\"sod_constraint|insert\\s+into\\s+sod_constraint).*"),
                changelog.getFilename() + " seeds a separation-of-duties set");
        }
    }

    @Test
    @WithMockUser(username = "admin")
    void aStaticSetRefusesAssignmentsThatBreakIt() throws Exception {
        int cashier = createRole("cashier", "VIEW_SCHOOLS");
        int auditor = createRole("auditor", "VIEW_SIGNUPS");
        CreatedUser dana = createUserThroughApi("ssd");

        createSet("money", "static", cashier, auditor).andExpect(status().isCreated())
            .andExpect(jsonPath("$.roles.length()").value(2));

        assignGlobal(dana.id(), roleId("user"), cashier).andExpect(status().isOk());
        assignGlobal(dana.id(), roleId("user"), cashier, auditor)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("money")));

        // A set that a user already breaks can't be created.
        int other = createRole("other", "VIEW_SCHOOLS");
        assignGlobal(dana.id(), roleId("user"), cashier, other).andExpect(status().isOk());
        createSet("clash", "static", cashier, other)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString(dana.username())));

        // A role in a set can't be deleted.
        mockMvc.perform(delete("/v2/roles/{id}", auditor))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("separation-of-duties")));
    }

    @Test
    @WithMockUser(username = "admin")
    void aDynamicSetLetsASessionHaveOnlySomeRolesActive() throws Exception {
        int viewer = createRole("viewer", "VIEW_USERS");
        int moderator = createRole("moderator", "VIEW_SIGNUPS");
        CreatedUser erik = createUserThroughApi("dsd");
        assignGlobal(erik.id(), roleId("user"), viewer, moderator).andExpect(status().isOk());
        createSet("review", "dynamic", viewer, moderator).andExpect(status().isCreated());

        MockHttpSession session = new MockHttpSession();
        // Both roles are off until switched on.
        mockMvc.perform(get("/v2/user").with(user(erik.username())).session(session)).andExpect(status().isForbidden());
        mockMvc.perform(get("/v2/user/me/session").with(user(erik.username())).session(session))
            .andExpect(jsonPath("$.switchable_roles.length()").value(2))
            .andExpect(jsonPath("$.active_role_ids.length()").value(0));

        activate(erik.username(), session, viewer).andExpect(status().isOk())
            .andExpect(jsonPath("$.active_role_ids[0]").value(viewer))
            .andExpect(jsonPath("$.permissions").value(org.hamcrest.Matchers.hasItem("VIEW_USERS")));
        mockMvc.perform(get("/v2/user").with(user(erik.username())).session(session)).andExpect(status().isOk());

        activate(erik.username(), session, viewer, moderator).andExpect(status().isConflict());
        activate(erik.username(), session, roleId("user")).andExpect(status().isBadRequest());

        // A senior and its junior can't share a dynamic set.
        createSet("judging", "dynamic", roleId("judge"), roleId("scorer")).andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "admin")
    void aReassignmentStopsConflictingRolesInAnOpenSession() throws Exception {
        int first = fixture.competition();
        int second = fixture.competition();
        int history = createScopedRole("history", "VIEW_SCORING_HISTORY");
        int checks = createScopedRole("checks", "VIEW_SCORING_CHECKS");
        CreatedUser owner = createUserThroughApi("scoped");
        createSet("review", "dynamic", history, checks).andExpect(status().isCreated());
        assign(owner.id(), history, first);
        assign(owner.id(), checks, second);

        MockHttpSession session = new MockHttpSession();
        String scores = "/v2/scoring/history/competition/{id}";
        String runs = "/v2/scoring/competition/{id}/check-runs";
        activate(owner.username(), session, history, checks).andExpect(status().isOk());
        mockMvc.perform(get(scores, first).with(user(owner.username())).session(session)).andExpect(status().isOk());
        mockMvc.perform(get(runs, second).with(user(owner.username())).session(session)).andExpect(status().isOk());

        assign(owner.id(), checks, first);
        // Check a protected endpoint before reading the session or touching the role switcher.
        mockMvc.perform(get(scores, first).with(user(owner.username())).session(session)).andExpect(status().isForbidden());
        mockMvc.perform(get(runs, first).with(user(owner.username())).session(session)).andExpect(status().isForbidden());
        activate(owner.username(), session, history, checks).andExpect(status().isConflict());
        mockMvc.perform(get("/v2/user/me/session").with(user(owner.username())).session(session))
            .andExpect(jsonPath("$.active_role_ids.length()").value(0))
            .andExpect(jsonPath("$.switchable_roles.length()").value(2));
        activate(owner.username(), session, history).andExpect(status().isOk());
        mockMvc.perform(get(scores, first).with(user(owner.username())).session(session)).andExpect(status().isOk());
        mockMvc.perform(get(runs, first).with(user(owner.username())).session(session)).andExpect(status().isForbidden());
    }

    private void assign(int userId, int roleId, int competitionId) throws Exception {
        mockMvc.perform(post("/v2/user/{id}/roles", userId).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("role_id", roleId, "competition_id", competitionId))))
            .andExpect(status().is2xxSuccessful());
    }

    private int createScopedRole(String prefix, String key) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("name", unique(prefix), "assignable_scope", "competition",
            "permissionIds", List.of(permissionIdByKey(key))));
        String response = mockMvc.perform(post("/v2/roles/create").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asInt();
    }

    @Test
    @WithMockUser(username = "admin")
    void aDynamicSetBlocksConcurrentHierarchyEditsUntilTheTransactionEnds() throws Exception {
        int senior = createRole("senior", "VIEW_USERS");
        int junior = createRole("junior", "VIEW_SIGNUPS");
        createSet("review", "dynamic", senior, junior).andExpect(status().isCreated());

        String lock = "LOCK TABLE role_hierarchy IN SHARE ROW EXCLUSIVE MODE NOWAIT";
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            try {
                SQLException conflict = assertThrows(SQLException.class, () -> statement.execute(lock));
                assertEquals("55P03", conflict.getSQLState(), conflict::getMessage);
                connection.rollback();

                TestTransaction.end();
                statement.execute(lock);
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }

    @Test
    @WithMockUser(username = "admin")
    void aDynamicSetCannotIncludeIndirectInheritance() throws Exception {
        int senior = createRole("senior", "VIEW_USERS");
        int middle = createRole("middle", "VIEW_SCHOOLS");
        int junior = createRole("junior", "VIEW_SIGNUPS");
        setJuniors(senior, middle).andExpect(status().isOk());
        setJuniors(middle, junior).andExpect(status().isOk());

        createSet("review", "dynamic", junior, senior).andExpect(status().isBadRequest());
        assertJuniors(senior, middle);
        assertJuniors(middle, junior);
    }

    @Test
    @WithMockUser(username = "admin")
    void anExistingDynamicSetPreventsDirectAndIndirectInheritance() throws Exception {
        int senior = createRole("senior", "VIEW_USERS");
        int middle = createRole("middle", "VIEW_SCHOOLS");
        int junior = createRole("junior", "VIEW_SIGNUPS");
        int other = createRole("other", "VIEW_SCHOOLS");
        CreatedUser owner = createUserThroughApi("owner");
        assignGlobal(owner.id(), senior).andExpect(status().isOk());
        createSet("review", "dynamic", senior, junior).andExpect(status().isCreated());
        setJuniors(senior, middle).andExpect(status().isOk());
        setJuniors(middle, other).andExpect(status().isOk());

        setJuniors(middle, junior).andExpect(status().isBadRequest());
        setJuniors(senior, junior).andExpect(status().isBadRequest());

        assertJuniors(senior, middle);
        assertJuniors(middle, other);
        assertEquals(List.of(senior), jdbc.queryForList(
            "SELECT role_id FROM user_role WHERE user_id = ?", Integer.class, owner.id()));
    }

    private ResultActions setJuniors(int senior, int junior) throws Exception {
        return mockMvc.perform(put("/v2/roles/{id}/juniors", senior).contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("junior_role_ids", List.of(junior)))));
    }

    private void assertJuniors(int senior, int junior) {
        assertEquals(List.of(junior), jdbc.queryForList(
            "SELECT junior_role_id FROM role_hierarchy WHERE senior_role_id = ?", Integer.class, senior));
    }

    @Test
    @WithMockUser(username = "admin")
    void listingNeedsViewRolesAndChangingNeedsTheKey() throws Exception {
        mockMvc.perform(get("/v2/sod-constraints")).andExpect(status().isOk());
        fixture.noRolesUser();
        mockMvc.perform(get("/v2/sod-constraints").with(user(E2EFixture.NO_ROLES_USER))).andExpect(status().isForbidden());
        // A valid body: validation answers 400 before the permission check.
        mockMvc.perform(post("/v2/sod-constraints").with(user(E2EFixture.NO_ROLES_USER))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", unique("forbidden"), "kind", "static",
                    "cardinality", 2, "role_ids", List.of(roleId("judge"), roleId("scorer"))))))
            .andExpect(status().isForbidden());
    }

    private ResultActions activate(String username, MockHttpSession session, Integer... roleIds) throws Exception {
        return mockMvc.perform(put("/v2/user/me/session/active-roles").with(user(username)).session(session)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("role_ids", List.of(roleIds)))));
    }

    private ResultActions createSet(String name, String kind, Integer... roleIds) throws Exception {
        return mockMvc.perform(post("/v2/sod-constraints").contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("name", unique(name), "kind", kind, "cardinality", 2,
                "role_ids", List.of(roleIds)))));
    }

    private ResultActions assignGlobal(int userId, Integer... roleIds) throws Exception {
        return mockMvc.perform(put("/v2/user/{id}/roles", userId).contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("roleIds", List.of(roleIds)))));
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

    @Test
    @WithMockUser(username = "admin")
    void aSetWithoutANameIsRefusedWithAFieldMessage() throws Exception {
        int first = createRole("noname_a", "VIEW_SCHOOLS");
        int second = createRole("noname_b", "VIEW_SIGNUPS");

        mockMvc.perform(post("/v2/sod-constraints").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("kind", "static", "cardinality", 2,
                    "role_ids", List.of(first, second)))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Invalid input"))
            .andExpect(jsonPath("$.message").value("name: must not be null"));
    }
}
