package com.arbitaja.backend.pam.adapter.in.web.access;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0005 phase 2: the administrative functions follow the escalation, self-assignment and
 * lock-out rules, are audited, and can be reviewed.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class AccessAdministrationE2ETests extends PamWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void migrationGrantsTheNewKeysToAdminOnly() {
        List<String> admin = jdbc.queryForList("""
            SELECT p.key FROM role_permission rp JOIN role r ON r.id = rp.role_id JOIN permission p ON p.id = rp.permission_id
            WHERE r.name = 'admin' AND p.key IN ('ASSIGN_ROLES', 'VIEW_AUDIT_LOG')""", String.class);
        List<String> user = jdbc.queryForList("""
            SELECT p.key FROM role_permission rp JOIN role r ON r.id = rp.role_id JOIN permission p ON p.id = rp.permission_id
            WHERE r.name = 'user' AND p.key IN ('ASSIGN_ROLES', 'VIEW_AUDIT_LOG')""", String.class);
        org.junit.jupiter.api.Assertions.assertEquals(2, admin.size());
        org.junit.jupiter.api.Assertions.assertTrue(user.isEmpty());
    }

    @Test
    @WithMockUser(username = "admin")
    void assigningARoleRecordsGrantorAuditEventAndShowsInReviews() throws Exception {
        CreatedUser alice = createUserThroughApi("assign");
        int roleId = createRole("viewers", "VIEW_USERS");

        assignRoles(alice.id(), roleId, userRoleId()).andExpect(status().isOk());

        mockMvc.perform(get("/v2/user/{id}/roles", alice.id()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.role_id == " + roleId + ")].granted_by_username").value(hasItem("admin")));
        mockMvc.perform(get("/v2/roles/{id}/users", roleId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].username").value(alice.username()));
        mockMvc.perform(get("/v2/user/{id}/permissions", alice.id()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].key").value(hasItem("VIEW_USERS")));
        mockMvc.perform(get("/v2/roles/{id}/permissions", roleId).param("object_type", "user"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].key").value("VIEW_USERS"));
        mockMvc.perform(get("/v2/audit-events")
                .param("action", "ROLE_ASSIGNED")
                .param("target_user_id", String.valueOf(alice.id())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].role_id").value(roleId))
            .andExpect(jsonPath("$.content[0].details.actor_username").value("admin"))
            .andExpect(jsonPath("$.content[0].details.role_name").value(org.hamcrest.Matchers.startsWith("viewers")));
    }

    @Test
    @WithMockUser(username = "admin")
    void anAssignerCannotGiveRolesWithPermissionsTheyLack() throws Exception {
        int assignerRole = createRole("assigner", "ASSIGN_ROLES");
        CreatedUser bob = createUserThroughApi("assigner");
        assignRoles(bob.id(), assignerRole, userRoleId()).andExpect(status().isOk());
        CreatedUser carol = createUserThroughApi("target");
        int adminRole = roleJpaRepository.findByName("admin").orElseThrow().getId();

        mockMvc.perform(put("/v2/user/{id}/roles", carol.id()).with(user(bob.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(rolesJson(adminRole, userRoleId())))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("MANAGE_USERS")));

        // A role whose permissions bob holds himself is fine.
        mockMvc.perform(put("/v2/user/{id}/roles", carol.id()).with(user(bob.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(rolesJson(assignerRole, userRoleId())))
            .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin")
    void nobodyAssignsThemselvesRoles() throws Exception {
        int roleId = createRole("self", "VIEW_USERS");
        int adminId = userJpaRepository.findByUsername("admin").orElseThrow().getId();
        int adminRole = roleJpaRepository.findByName("admin").orElseThrow().getId();

        assignRoles(adminId, adminRole, userRoleId(), roleId)
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin")
    void theLastUserWhoCanAssignAndManageRolesCannotLoseThem() throws Exception {
        int adminId = userJpaRepository.findByUsername("admin").orElseThrow().getId();
        Integer holders = jdbc.queryForObject("""
            SELECT COUNT(*) FROM (
              SELECT ur.user_id FROM user_role ur JOIN role_permission rp ON rp.role_id = ur.role_id
              JOIN permission p ON p.id = rp.permission_id
              WHERE p.key IN ('ASSIGN_ROLES', 'MANAGE_ROLES') GROUP BY ur.user_id HAVING COUNT(DISTINCT p.key) = 2) h
            """, Integer.class);
        org.junit.jupiter.api.Assumptions.assumeTrue(holders != null && holders == 1,
            "only meaningful while admin is the only holder");

        int adminRole = roleJpaRepository.findByName("admin").orElseThrow().getId();
        Integer[] otherRoles = jdbc.queryForList("SELECT role_id FROM user_role WHERE user_id = ? AND role_id <> ?",
            Integer.class, adminId, adminRole).toArray(Integer[]::new);

        assignRoles(adminId, otherRoles)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("ASSIGN_ROLES")));
    }

    @Test
    @WithMockUser(username = E2EFixture.NO_ROLES_USER)
    void theAuditLogNeedsViewAuditLog() throws Exception {
        fixture.noRolesUser();
        mockMvc.perform(get("/v2/audit-events")).andExpect(status().isForbidden());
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

    private int userRoleId() {
        return roleJpaRepository.findByName("user").orElseThrow().getId();
    }

    private org.springframework.test.web.servlet.ResultActions assignRoles(int userId, Integer... roleIds) throws Exception {
        return mockMvc.perform(put("/v2/user/{id}/roles", userId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(rolesJson(roleIds)));
    }

    private String rolesJson(Integer... roleIds) throws Exception {
        return objectMapper.writeValueAsString(java.util.Map.of("roleIds", List.of(roleIds)));
    }
}
