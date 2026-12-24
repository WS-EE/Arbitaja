package com.arbitaja.backend.pam.adapter.in.web.apikey;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import com.arbitaja.backend.pam.core.domain.exception.ApiKeyException;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySecret;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySettings;
import com.arbitaja.backend.pam.core.port.in.agent.ManageAgentAccountsUseCase;
import tools.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0005 phase 3: personal API keys and script accounts.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class ApiKeyE2ETests extends PamWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ManageAgentAccountsUseCase agentAccounts;

    @Autowired
    private ApiKeySettings settings;

    @Test
    @WithMockUser(username = "admin")
    void aRegisteredAgentCannotReceivePasswordOrPersonalKeyCredentials() throws Exception {
        int competition = fixture.competition();
        String response = mockMvc.perform(post("/v2/scoring/competition/{id}/agents", competition)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"lab\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String username = "agent-" + competition + "-lab";
        int id = userJpaRepository.findByUsername(username).orElseThrow().getId();
        String keyRequest = objectMapper.writeValueAsString(Map.of("name", "extra", "competition_id", competition));
        String profile = objectMapper.writeValueAsString(Map.of("username", username, "full_name", "Lab",
            "email", username + "@agents.invalid", "login_enabled", true));

        mockMvc.perform(put("/v2/user/{id}", id).contentType(MediaType.APPLICATION_JSON).content(profile))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(containsString("agent keys")));
        mockMvc.perform(put("/v2/user/change-password/{id}", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"newPassword\":\"test-only-password\"}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(containsString("agent keys")));
        mockMvc.perform(post("/v2/user/{id}/api-keys", id).contentType(MediaType.APPLICATION_JSON).content(keyRequest))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(containsString("agent keys")));
        mockMvc.perform(post("/v2/user/me/api-keys").with(user(username))
                .contentType(MediaType.APPLICATION_JSON).content(keyRequest))
            .andExpect(status().isConflict());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM api_key WHERE user_id = ? AND kind = 'score'",
            Integer.class, id));
        String agentKey = objectMapper.readTree(response).get("key").get("key").asText();
        mockMvc.perform(get("/v2/scoring/agent/assignment").header("X-API-KEY", agentKey))
            .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @WithMockUser(username = "admin")
    void previouslyIssuedAgentPasswordsAndPersonalKeysCannotAuthenticate(boolean builtin) throws Exception {
        int competition = fixture.competition();
        Instant expiry = Instant.now().plus(1, ChronoUnit.DAYS);
        var account = builtin ? agentAccounts.createBuiltinAccount(competition, expiry)
            : agentAccounts.createAccount(competition, "external", expiry);
        jdbc.update("INSERT INTO scoring_agent (competition_id, user_id, name, builtin) VALUES (?, ?, ?, ?)",
            competition, account.userId(), builtin ? "Server Built-in Agent" : "external", builtin);
        var owner = userJpaRepository.findById(account.userId()).orElseThrow();
        owner.setSaltedPassword(passwordEncoder.encode("test-only-password"));
        owner.setLoginEnabled(true);
        userJpaRepository.saveAndFlush(owner);
        ApiKeySecret personal = ApiKeySecret.generate();
        jdbc.update("""
            INSERT INTO api_key (user_id, name, key_hash, key_prefix, competition_id, expires_at, kind)
            VALUES (?, 'legacy', ?, ?, ?, now() + interval '1 day', 'score')
            """, owner.getId(), personal.hash(), personal.displayPrefix(), competition);

        mockMvc.perform(formLogin("/login-user").user(owner.getUsername()).password("test-only-password"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/v2/scoring/history").header("X-API-KEY", personal.value())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        assertEquals(0, jdbc.queryForObject(
            "SELECT count(*) FROM api_key WHERE user_id = ? AND kind = 'score' AND last_used_at IS NOT NULL",
            Integer.class, owner.getId()));
    }

    @Test
    @WithMockUser(username = "admin")
    void standaloneAgentRenewalEnforcesTheLimit() throws Exception {
        int competition = fixture.competition();
        String path = "/v2/scoring/competition/{id}/agents";
        String registered = mockMvc.perform(post(path, competition)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"lab\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int agent = objectMapper.readTree(registered).get("agent").get("id").asInt();

        for (int i = 1; i < settings.maxActivePerUser(); ++i) {
            mockMvc.perform(post(path + "/{agent}/key", competition, agent)).andExpect(status().isCreated());
        }
        mockMvc.perform(post(path + "/{agent}/key", competition, agent)).andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("API_KEY_MAX_ACTIVE_PER_USER")));
        assertEquals(settings.maxActivePerUser(), jdbc.queryForObject(
            "SELECT count(*) FROM api_key WHERE user_id = (SELECT user_id FROM scoring_agent WHERE id = ?)",
            Integer.class, agent));
    }

    @Test
    void builtinAgentAutomaticRenewalEnforcesTheLimit() {
        int competition = fixture.competition();
        Instant expiry = Instant.now().plus(7, ChronoUnit.DAYS);
        var account = agentAccounts.createBuiltinAccount(competition, expiry);
        for (int i = 1; i < settings.maxActivePerUser(); ++i) {
            agentAccounts.renewBuiltinKey(account.userId(), competition, expiry, false);
        }
        var error = assertThrows(ApiKeyException.class,
            () -> agentAccounts.renewBuiltinKey(account.userId(), competition, expiry, false));
        assertTrue(error.getMessage().contains("API_KEY_MAX_ACTIVE_PER_USER"));
        assertEquals(settings.maxActivePerUser(), agentAccounts.keysOf(account.userId()).size());
        assertTrue(agentAccounts.activeKeyExpiry(account.userId(), account.key().secret()).isPresent());
    }

    @Test
    void migrationAddsScorerRoleAndKeyPermissionAndDropsApiToken() {
        Map<String, Object> scorer = jdbc.queryForMap("SELECT is_system, assignable_scope FROM role WHERE name = 'scorer'");
        assertEquals(true, scorer.get("is_system"));
        assertEquals("any", scorer.get("assignable_scope"));
        assertEquals(List.of("RECORD_SCORING_RESULTS"), jdbc.queryForList("""
            SELECT p.key FROM role_permission rp JOIN role r ON r.id = rp.role_id JOIN permission p ON p.id = rp.permission_id
            WHERE r.name = 'scorer'""", String.class));
        assertEquals(1, jdbc.queryForObject("""
            SELECT COUNT(*) FROM role_permission rp JOIN role r ON r.id = rp.role_id JOIN permission p ON p.id = rp.permission_id
            WHERE r.name = 'admin' AND p.key = 'MANAGE_API_KEYS'""", Integer.class));
        assertEquals(0, jdbc.queryForObject(
            "SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'api_token'", Integer.class));
        assertEquals(0, jdbc.queryForObject(
            "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'user' AND column_name = 'default_token_id'",
            Integer.class));
    }

    @Test
    @WithMockUser(username = "admin")
    void ownKeyIsShownOnceListedWithoutSecretAndStopsWorkingWhenRevoked() throws Exception {
        JsonNode created = createOwnKey("Ansible");
        String secret = created.get("secret").asText();
        int keyId = created.get("key").get("id").asInt();
        assertTrue(secret.startsWith(created.get("key").get("key_prefix").asText()));
        assertEquals("ACTIVE", created.get("key").get("state").asText());

        String stored = jdbc.queryForObject("SELECT key_hash FROM api_key WHERE id = ?", String.class, keyId);
        assertTrue(!stored.contains(secret.substring(4)));

        mockMvc.perform(get("/v2/user/me/api-keys"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == " + keyId + ")].name").value(hasItem("Ansible")))
            .andExpect(jsonPath("$[0].secret").doesNotExist());

        mockMvc.perform(delete("/v2/user/me/api-keys/{id}", keyId)).andExpect(status().isOk());

        mockMvc.perform(get("/v2/user/me/api-keys"))
            .andExpect(jsonPath("$[?(@.id == " + keyId + ")].state").value(hasItem("REVOKED")));
        mockMvc.perform(post("/v2/scoring/history").header("X-API-KEY", secret)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/v2/audit-events").param("action", "API_KEY_REVOKED"))
            .andExpect(jsonPath("$.content[0].details.key_name").value("Ansible"));
    }

    @Test
    @WithMockUser(username = E2EFixture.NO_ROLES_USER)
    void usersWhoCannotRecordCannotCreateKeys() throws Exception {
        fixture.noRolesUser();
        mockMvc.perform(post("/v2/user/me/api-keys").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"mine\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    void aKeyCannotCallOtherEndpoints() throws Exception {
        String secret = createOwnKeyAs("admin");

        mockMvc.perform(get("/v2/user/auth").header("X-API-KEY", secret))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/v2/user/me/api-keys").header("X-API-KEY", secret))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "admin")
    void scriptAccountCannotLogInButAdminCanGiveItAKey() throws Exception {
        CreatedUser script = createUserThroughApi("script");
        int scorerRole = roleJpaRepository.findByName("scorer").orElseThrow().getId();
        int userRole = roleJpaRepository.findByName("user").orElseThrow().getId();
        mockMvc.perform(put("/v2/user/{id}/roles", script.id()).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("roleIds", List.of(scorerRole, userRole)))))
            .andExpect(status().isOk());
        mockMvc.perform(put("/v2/user/{id}", script.id()).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.createObjectNode()
                    .put("username", script.username())
                    .put("full_name", "Script")
                    .put("email", unique("script") + "@example.com")
                    .put("login_enabled", false).toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.login_enabled").value(false));

        mockMvc.perform(formLogin("/login-user").user(script.username()).password(script.password()))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/v2/user/{id}/api-keys", script.id()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"network checks\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.key.owner_username").value(script.username()))
            .andExpect(jsonPath("$.key.created_by_username").value("admin"));

        mockMvc.perform(get("/v2/api-keys").param("owner_user_id", String.valueOf(script.id())).param("state", "ACTIVE"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].name").value("network checks"));

        // Deleting the user deletes their keys: credentials, not history.
        mockMvc.perform(delete("/v2/user/{id}", script.id())).andExpect(status().isOk());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM api_key WHERE user_id = ?", Integer.class, script.id()));
    }

    @Test
    @WithMockUser(username = "admin")
    void adminCannotCreateAKeyForSomeoneWhoCannotRecord() throws Exception {
        CreatedUser viewer = createUserThroughApi("viewer");

        mockMvc.perform(post("/v2/user/{id}/api-keys", viewer.id()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"useless\"}"))
            .andExpect(status().isConflict());
    }

    @Test
    @WithMockUser(username = "admin")
    void expiryBeyondTheMaximumIsRefusedAndSettingsAreReadable() throws Exception {
        mockMvc.perform(get("/v2/api-keys/settings"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.max_lifetime_days").value(365));
        mockMvc.perform(post("/v2/user/me/api-keys").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"too long\",\"expires_at\":\"2100-01-01T00:00:00Z\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void theOverviewNeedsManageApiKeys() throws Exception {
        fixture.noRolesUser();
        mockMvc.perform(get("/v2/api-keys").with(user(E2EFixture.NO_ROLES_USER)))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/v2/api-keys").with(user("admin")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[*].key_hash").value(not(hasItem(org.hamcrest.Matchers.anything()))));
    }

    private JsonNode createOwnKey(String name) throws Exception {
        String response = mockMvc.perform(post("/v2/user/me/api-keys").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.createObjectNode().put("name", name).toString()))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    private String createOwnKeyAs(String username) throws Exception {
        String response = mockMvc.perform(post("/v2/user/me/api-keys").with(user(username))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"k\"}"))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("secret").asText();
    }

    @Test
    @WithMockUser(username = "admin")
    void aKeyCannotBeLimitedToADeletedCompetition() throws Exception {
        int competitionId = fixture.competition();
        jdbc.update("UPDATE competition SET archived_at = now(), deleted_at = now() WHERE id = ?", competitionId);

        mockMvc.perform(post("/v2/user/me/api-keys").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.createObjectNode().put("name", "deleted").put("competition_id", competitionId)
                    .toString()))
            .andExpect(status().isNotFound());
    }
}
