package com.arbitaja.backend.scoring.adapter.in.web.builtin;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.scoring.adapter.in.web.ScoringWebE2EBase;
import com.arbitaja.backend.scoring.core.port.in.builtin.MaintainBuiltinAgentUseCase;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The Server Built-in Agent's endpoints and permissions (spec 0042), with BUILTIN_AGENT_ENABLED on and its
 * folder in a temporary directory. The test transaction never commits, so the files written after a commit
 * (keys, configuration) aren't checked here: the unit tests of the reconcile cover them.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class BuiltinAgentE2ETests extends ScoringWebE2EBase {

    private static final Path DIR;

    static {
        try {
            DIR = Files.createTempDirectory("arbitaja-builtin-e2e");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final String BASE = "/v2/scoring/competition/{competitionId}";

    @DynamicPropertySource
    static void builtinAgent(DynamicPropertyRegistry registry) {
        registry.add("app.builtin-agent.enabled", () -> "true");
        registry.add("app.builtin-agent.dir", DIR::toString);
        registry.add("app.builtin-agent.reconcile-interval", () -> "PT24H");
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MaintainBuiltinAgentUseCase maintain;

    @Autowired
    private BuiltinAgentRepositoryPort repository;

    @PersistenceContext
    private EntityManager entityManager;

    private int competitionId;
    private int hostId;

    @BeforeEach
    void setUp() throws Exception {
        competitionId = fixture.competition();
        maintain.ensureFor(competitionId);
        hostId = objectMapper.readTree(mockMvc.perform(post(BASE + "/target-hosts", competitionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "web", "address", "10.0.0.10", "jump_address", "jump.example"))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asInt();
    }

    @Test
    void everyCompetitionHasTheBuiltinAgentButNotAsDefault() throws Exception {
        mockMvc.perform(get(BASE + "/agents", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].name").value("Server Built-in Agent"))
            .andExpect(jsonPath("$[0].builtin").value(true))
            .andExpect(jsonPath("$[0].is_default").value(false))
            .andExpect(jsonPath("$[0].username").value("agent-" + competitionId + "-builtin"));

        mockMvc.perform(post(BASE + "/agents", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "lab"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.agent.is_default").value(true));
    }

    @Test
    void theBuiltinAgentCantBeRenamedDeletedOrGivenAKey() throws Exception {
        int builtinId = builtinAgentId();

        mockMvc.perform(post(BASE + "/agents", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "builtin"))))
            .andExpect(status().isConflict());
        mockMvc.perform(put(BASE + "/agents/{agentId}", competitionId, builtinId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "renamed"))))
            .andExpect(status().isConflict());
        mockMvc.perform(put(BASE + "/agents/{agentId}", competitionId, builtinId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("allowed_addresses", List.of("10.0.0.0/8")))))
            .andExpect(status().isConflict());
        mockMvc.perform(post(BASE + "/agents/{agentId}/key", competitionId, builtinId))
            .andExpect(status().isConflict());
        mockMvc.perform(delete(BASE + "/agents/{agentId}", competitionId, builtinId))
            .andExpect(status().isConflict());
        mockMvc.perform(put(BASE + "/agents/{agentId}", competitionId, builtinId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("round_interval_seconds", 120))))
            .andExpect(status().isOk());
    }

    @Test
    void aSecretIsWrittenToTheVolumeAndNeverReturned() throws Exception {
        String key = ed25519Key();
        mockMvc.perform(put(BASE + "/builtin-agent/secret", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("host_id", hostId, "jump", false, "kind", "private_key", "value", key))))
            .andExpect(status().isOk());
        mockMvc.perform(put(BASE + "/builtin-agent/logins", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("host_key_checking", "strict",
                    "logins", List.of(Map.of("host_id", hostId, "jump", false, "user", "root"))))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.host_key_checking").value("strict"));

        String body = mockMvc.perform(get(BASE + "/builtin-agent/logins", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.logins[0].user").value("root"))
            .andExpect(jsonPath("$.logins[0].private_key.set").value(true))
            .andExpect(jsonPath("$.logins[0].private_key.fingerprint").value(startsWith("SHA256:")))
            .andExpect(jsonPath("$.logins[0].private_key.set_by").value("admin"))
            .andExpect(jsonPath("$.hosts[0].target.user").value("root"))
            .andExpect(jsonPath("$.hosts[0].target.missing").doesNotExist())
            .andExpect(jsonPath("$.hosts[0].jump.missing").value("No user and no private key or password"))
            .andReturn().getResponse().getContentAsString();
        assertFalse(body.contains("PRIVATE KEY"), "the key never comes back");
        String file = jdbc.queryForObject("SELECT key_file FROM builtin_agent_login WHERE competition_id = ?",
            String.class, competitionId);
        assertEquals(key.strip() + "\n", Files.readString(DIR.resolve("config/secrets").resolve(file)));
        String audit = jdbc.queryForObject("""
            SELECT details::text FROM audit_event WHERE action = 'BUILTIN_AGENT_SECRET_SET' AND competition_id = ?""",
            String.class, competitionId);
        assertTrue(audit.contains("SHA256:") && !audit.contains("PRIVATE KEY"), audit);

        mockMvc.perform(delete(BASE + "/builtin-agent/secret", competitionId)
                .param("host_id", String.valueOf(hostId)).param("kind", "private_key"))
            .andExpect(status().isOk());
        mockMvc.perform(get(BASE + "/builtin-agent/logins", competitionId))
            .andExpect(jsonPath("$.logins[0].private_key.set").value(false));
    }

    @Test
    void keysWithAPassphraseAndOffForACompetitionAreRefused() throws Exception {
        mockMvc.perform(put(BASE + "/builtin-agent/secret", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("kind", "private_key", "value", "not a key"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("private_key")));
        mockMvc.perform(put(BASE + "/builtin-agent/logins", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("host_key_checking", "off"))))
            .andExpect(status().isBadRequest());
    }

    @Test
    void hostKeysAreEnteredAndRemoved() throws Exception {
        String keyData = Base64.getEncoder().encodeToString(ed25519Blob());
        mockMvc.perform(post(BASE + "/builtin-agent/host-keys", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("host_name", "10.0.0.10", "key", "ssh-ed25519 " + keyData))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.source").value("entered"));
        String fingerprint = objectMapper.readTree(mockMvc.perform(get(BASE + "/builtin-agent/host-keys", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].host_name", hasItem("10.0.0.10")))
            .andReturn().getResponse().getContentAsString()).get(0).get("fingerprint").asText();
        mockMvc.perform(post(BASE + "/builtin-agent/host-keys", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("host_name", "10.0.0.10", "key", "ssh-ed25519 " + keyData))))
            .andExpect(status().isConflict());

        mockMvc.perform(delete(BASE + "/builtin-agent/host-keys", competitionId)
                .param("host_name", "10.0.0.10").param("fingerprint", fingerprint))
            .andExpect(status().isOk());
        mockMvc.perform(delete(BASE + "/builtin-agent/host-keys", competitionId)
                .param("host_name", "10.0.0.10").param("fingerprint", fingerprint))
            .andExpect(status().isNotFound());
    }

    @Test
    void aSecondRemovalDoesNotHideARelearnedKeyOrLetAnOldAcknowledgementDeleteANewRequest() throws Exception {
        String path = BASE + "/builtin-agent/host-keys";
        String key = " ssh-ed25519 " + Base64.getEncoder().encodeToString(ed25519Blob()) + "\n";
        Path state = Files.createDirectories(DIR.resolve("state"));
        Files.writeString(state.resolve("known_hosts-" + competitionId), "host-a" + key + "host-b" + key);
        String fingerprint = objectMapper.readTree(mockMvc.perform(get(path, competitionId))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get(0).get("fingerprint").asText();
        mockMvc.perform(delete(path, competitionId).param("host_name", "host-a").param("fingerprint", fingerprint))
            .andExpect(status().isOk());
        var first = repository.findForgottenKeys(competitionId).getFirst();
        Files.writeString(state.resolve("forget-applied-" + competitionId),
            "# forgotten at " + first.forgottenAt() + "\nhost-a " + fingerprint + "\n");

        mockMvc.perform(delete(path, competitionId).param("host_name", "host-b").param("fingerprint", fingerprint))
            .andExpect(status().isOk());
        mockMvc.perform(get(path, competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].host_name").value("host-a"));

        // Simulate a repeat at the same clock reading, then cleanup based on the earlier snapshot.
        repository.addForgottenKey(competitionId, "host-a", fingerprint, first.forgottenAt(), fixture.adminId());
        repository.deleteForgottenKey(first);
        assertEquals(2, repository.findForgottenKeys(competitionId).size());
        mockMvc.perform(get(path, competitionId)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void theServerSettingsNeedTheGlobalKey() throws Exception {
        mockMvc.perform(put("/v2/scoring/builtin-agent").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("host_key_checking", "strict", "default_login", Map.of("user", "arbitaja", "port", 22)))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.host_key_checking").value("strict"))
            .andExpect(jsonPath("$.default_login.user").value("arbitaja"));
        mockMvc.perform(put("/v2/scoring/builtin-agent/competitions/{competitionId}", competitionId)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("use_server_logins", true))))
            .andExpect(status().isOk());
        mockMvc.perform(get(BASE + "/builtin-agent/logins", competitionId))
            .andExpect(jsonPath("$.use_server_logins").value(true))
            .andExpect(jsonPath("$.hosts[0].target.user").value("arbitaja"))
            .andExpect(jsonPath("$.hosts[0].target.user_from").value("server default"));

        String organiser = organiserOf(competitionId);
        mockMvc.perform(get("/v2/scoring/builtin-agent").with(user(organiser)))
            .andExpect(status().isForbidden());
        mockMvc.perform(get(BASE + "/builtin-agent/logins", competitionId).with(user(organiser)))
            .andExpect(status().isOk());

        fixture.noRolesUser();
        mockMvc.perform(get(BASE + "/builtin-agent/logins", competitionId).with(user(com.arbitaja.backend.common.E2EFixture.NO_ROLES_USER)))
            .andExpect(status().isForbidden());
    }

    @Test
    void anArchivedCompetitionRefusesChanges() throws Exception {
        jdbc.update("UPDATE competition SET end_time = now() - interval '1 minute', start_time = now() - interval '1 day', "
            + "score_showtime = NULL, publish_scores = true, archived_at = now() WHERE id = ?", competitionId);
        entityManager.clear(); // the competition was loaded before the update above
        mockMvc.perform(put(BASE + "/builtin-agent/logins", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("logins", List.of()))))
            .andExpect(status().isConflict());
    }

    @Test
    void deletingATargetHostRemovesItsLogins() throws Exception {
        mockMvc.perform(put(BASE + "/builtin-agent/logins", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("logins", List.of(Map.of("host_id", hostId, "user", "root"))))))
            .andExpect(status().isOk());
        mockMvc.perform(delete(BASE + "/target-hosts/{hostId}", competitionId, hostId))
            .andExpect(status().isOk());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM builtin_agent_login WHERE target_host_id = ?",
            Integer.class, hostId));
    }

    @Test
    void theBuiltinAgentsAccountDoesntBlockDeletingTheCompetition() throws Exception {
        mockMvc.perform(delete("/v2/competition/{id}", competitionId))
            .andExpect(status().is2xxSuccessful());
    }

    // Helpers

    private int builtinAgentId() {
        return jdbc.queryForObject("SELECT id FROM scoring_agent WHERE competition_id = ? AND builtin", Integer.class,
            competitionId);
    }

    private String organiserOf(int competition) {
        String username = unique("e2e-organiser");
        int userId = jdbc.queryForObject("""
            INSERT INTO "user" (username, salted_password, login_enabled) VALUES (?, '!', false) RETURNING id""",
            Integer.class, username);
        jdbc.update("""
            INSERT INTO user_role (user_id, role_id, competition_id)
            SELECT ?, id, ? FROM role WHERE name = 'organiser'""", userId, competition);
        return username;
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private static String ed25519Key() throws Exception {
        byte[] der = KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPrivate().getEncoded();
        return "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
            .encodeToString(der) + "\n-----END PRIVATE KEY-----\n";
    }

    private static byte[] ed25519Blob() {
        byte[] type = "ssh-ed25519".getBytes(StandardCharsets.US_ASCII);
        return ByteBuffer.allocate(4 + type.length + 4 + 32).putInt(type.length).put(type).putInt(32).put(new byte[32]).array();
    }
}
