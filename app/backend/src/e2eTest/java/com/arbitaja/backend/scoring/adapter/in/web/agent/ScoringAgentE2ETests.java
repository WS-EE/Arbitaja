package com.arbitaja.backend.scoring.adapter.in.web.agent;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.CommittedPurgeData;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.scoring.adapter.in.web.ScoringWebE2EBase;
import com.arbitaja.backend.scoring.core.domain.model.check.AgentMode;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0023 phase 1 with a fake agent: setup, the assignment, outcomes, holds, closing, keys on their own
 * paths, and the chart running past the end time.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class ScoringAgentE2ETests extends ScoringWebE2EBase {

    private static final String BASE = "/v2/scoring/competition/{competitionId}";

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private ScoreLockPort scoreLocks;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private com.arbitaja.backend.competition.core.port.in.purge.PurgeDeletedDataUseCase purgeDeletedData;

    private int competitionId;
    private int competitorId;
    private String competitorAlias;
    private int criterionId;
    private int hostId;
    private int scriptId;
    private int agentId;
    private String agentKey;
    private int checkId;

    @BeforeEach
    void setUp() throws Exception {
        E2EFixture.ActiveCompetition competition = fixture.activeCompetition();
        competitionId = competition.competitionId();
        competitorId = competition.competitorId();
        competitorAlias = jdbc.queryForObject("SELECT alias FROM competitor WHERE id = ?", String.class, competitorId);
        criterionId = checkedCriterion(2.0);

        mockMvc.perform(put(BASE + "/competitor-variables/{competitorId}", competitionId, competitorId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"variables\": {\"team\": 7}}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.variables.team").value("7"));
        hostId = idOf(mockMvc.perform(post(BASE + "/target-hosts", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "web", "address", "10.0.{{team}}.10", "jump_address", "jump-{{team}}.ws.ee"))))
            .andExpect(status().isCreated()));
        scriptId = idOf(mockMvc.perform(post(BASE + "/scripts", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "hostname", "interpreter", "bash", "body", "hostname\n"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.sha256").value(not(empty()))));
        JsonNode registered = body(mockMvc.perform(post(BASE + "/agents", competitionId)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "lab"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.agent.username").value("agent-" + competitionId + "-lab")));
        agentId = registered.get("agent").get("id").asInt();
        agentKey = registered.get("key").get("key").asText();
        checkId = idOf(mockMvc.perform(post(BASE + "/checks", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("criterion_id", criterionId, "script_id", scriptId, "target_host_id", hostId,
                    "transport", "ssh", "match_rule", "regex", "expected_output", "^team{{team}}$"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.timeout_seconds").value(30)));
    }

    // Helpers

    private int checkedCriterion(double total) throws Exception {
        return idOf(mockMvc.perform(post("/v2/scoring/criteria").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", unique("checked"), "is_manual", false, "total_points", total,
                    "competition_id", competitionId))))
            .andExpect(status().isCreated()));
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private int idOf(ResultActions result) throws Exception {
        return body(result).get("id").asInt();
    }

    private ResultActions assignment(String key) throws Exception {
        return mockMvc.perform(get("/v2/scoring/agent/assignment").header("X-API-KEY", key));
    }

    private Map<String, Object> outcome(String outcome) {
        return Map.of("run_id", UUID.randomUUID().toString(), "check_id", checkId, "competitor_id", competitorId,
            "started_at", Instant.now().toString(), "duration_ms", 120, "outcome", outcome,
            "stdout", "team7\n", "stderr", "");
    }

    private ResultActions report(List<Map<String, Object>> outcomes) throws Exception {
        return mockMvc.perform(post("/v2/scoring/agent/outcomes").header("X-API-KEY", agentKey)
            .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("outcomes", outcomes))));
    }

    private String reportOne(String outcome) throws Exception {
        return body(report(List.of(outcome(outcome))).andExpect(status().isOk())).get("results").get(0).get("status").asText();
    }

    private Double currentPoints() {
        List<Double> points = jdbc.queryForList("""
            SELECT points_given FROM scoring_history h
            WHERE competition_id = ? AND competitor_id = ? AND scoring_criteria_id = ?
              AND NOT EXISTS (SELECT 1 FROM scoring_history r WHERE r.replaces_id = h.id)
            ORDER BY created_at DESC, id DESC LIMIT 1""", Double.class, competitionId, competitorId, criterionId);
        return points.isEmpty() ? null : points.getFirst();
    }

    private int rowsFromCheck() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM scoring_history WHERE scoring_check_id = ?", Integer.class, checkId);
    }

    /** Changes rows behind JPA's back: flush first, clear after, so the next request reads the new values. */
    private void sql(String statement, Object... args) {
        entityManager.flush();
        jdbc.update(statement, args);
        entityManager.clear();
    }

    private void endCompetitionAnHourAgo() {
        sql("""
            UPDATE competition SET start_time = now() - interval '3 hours', end_time = now() - interval '1 hour',
                   score_showtime = NULL WHERE id = ?""", competitionId);
    }

    private ResultActions setPoints(double points) throws Exception {
        return mockMvc.perform(put(BASE + "/competitor/{competitorId}/criteria/{criterionId}/hold", competitionId,
            competitorId, criterionId).contentType(MediaType.APPLICATION_JSON).content(json(Map.of("points", points))));
    }

    private ResultActions release() throws Exception {
        return mockMvc.perform(delete(BASE + "/competitor/{competitorId}/criteria/{criterionId}/hold", competitionId,
            competitorId, criterionId));
    }

    // Tests

    @Test
    void theAssignmentHoldsFilledValuesAndNoNamesAndAnswers304WhileUnchanged() throws Exception {
        int unfilled = fixture.competitor(fixture.school(), competitionId);

        String body = assignment(agentKey)
            .andExpect(status().isOk())
            .andExpect(header().exists("ETag"))
            .andExpect(jsonPath("$.competition.scoring_open").value(true))
            .andExpect(jsonPath("$.agent.round_interval_seconds").value(120))
            .andExpect(jsonPath("$.scripts[0].body").value("hostname\n"))
            .andExpect(jsonPath("$.checks[0].match_rule").value("regex"))
            .andExpect(jsonPath("$.checks[0].targets.length()").value(1))
            .andExpect(jsonPath("$.checks[0].targets[0].competitor_id").value(competitorId))
            .andExpect(jsonPath("$.checks[0].targets[0].variables.team").value("7"))
            .andExpect(jsonPath("$.checks[0].targets[0].address").value("10.0.7.10"))
            .andExpect(jsonPath("$.checks[0].targets[0].jump_address").value("jump-7.ws.ee"))
            .andExpect(jsonPath("$.checks[0].targets[0].expected_output").value("^team7$"))
            .andExpect(jsonPath("$.checks[0].targets[0].pattern").value("^team7$"))
            .andReturn().getResponse().getContentAsString();
        assertFalse(body.contains(competitorAlias), "no competitor names or emails");
        assertFalse(body.contains("@example.com"));

        String etag = assignment(agentKey).andReturn().getResponse().getHeader("ETag");
        mockMvc.perform(get("/v2/scoring/agent/assignment").header("X-API-KEY", agentKey).header("If-None-Match", etag))
            .andExpect(status().isNotModified());

        // The Checks tab names what the second competitor lacks.
        mockMvc.perform(get(BASE + "/check-runs", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.unfilled[?(@.competitor_id==" + unfilled + ")].missing_variables[0]").value("team"))
            .andExpect(jsonPath("$.agents[0].last_seen_at").exists());
    }

    @Test
    void eachKindOfKeyWorksOnlyOnItsOwnPaths() throws Exception {
        String personalKey = createPersonalApiKey(competitionId);
        assignment(personalKey).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/v2/scoring/history").header("X-API-KEY", agentKey).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("competition_id", competitionId, "competitor_id", competitorId,
                    "criteria_id", criterionId, "points", 1))))
            .andExpect(status().isUnauthorized());
        assignment("arb_unknown").andExpect(status().isUnauthorized());
    }

    @Test
    void passRecordsTheTotalFailZeroErrorNothingAndRepeatsAppendNothing() throws Exception {
        assertEquals("recorded", reportOne("pass"));
        assertEquals(2.0, currentPoints());
        assertEquals("unchanged", reportOne("pass"));
        assertEquals("unchanged", reportOne("error"));
        assertEquals(2.0, currentPoints());
        assertEquals("recorded", reportOne("fail"));
        assertEquals(0.0, currentPoints());
        assertEquals(2, rowsFromCheck());

        Map<String, Object> row = jdbc.queryForMap("""
            SELECT h.scoring_host_id, h.result, u.username FROM scoring_history h JOIN "user" u ON u.id = h.added_by_user_id
            WHERE h.scoring_check_id = ? ORDER BY h.id LIMIT 1""", checkId);
        assertEquals(hostId, row.get("scoring_host_id"));
        assertEquals("team7\n", row.get("result"));
        assertEquals("agent-" + competitionId + "-lab", row.get("username"));

        mockMvc.perform(get(BASE + "/check-runs", competitionId))
            .andExpect(jsonPath("$.runs[0].outcome").value("fail"))
            .andExpect(jsonPath("$.runs[0].stdout").value("team7\n"));
    }

    @Test
    void nulInEitherStreamKeepsTheWholeBatchAndTheRecordedOutput() throws Exception {
        UUID run = UUID.randomUUID();
        Map<String, Object> pass = new java.util.HashMap<>(outcomeWithRun("pass", run, "warning\0line"));
        pass.put("stdout", "file1\0file2\0");
        Map<String, Object> fail = new java.util.HashMap<>(outcome("fail"));
        fail.put("competitor_id", fixture.competitor(fixture.school(), competitionId));

        report(List.of(pass, fail))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.results[0].status").value("recorded"))
            .andExpect(jsonPath("$.results[1].status").value("recorded"));
        assertEquals(2, rowsFromCheck());
        assertEquals(2.0, currentPoints());
        assertEquals(0.0, jdbc.queryForObject("""
            SELECT points_given FROM scoring_history WHERE scoring_check_id = ? AND competitor_id = ?""",
            Double.class, checkId, fail.get("competitor_id")));
        Map<String, Object> latest = jdbc.queryForMap(
            "SELECT stdout, stderr FROM scoring_check_run WHERE run_id = ?", run);
        assertEquals("file1\uFFFDfile2\uFFFD", latest.get("stdout"));
        assertEquals("warning\uFFFDline", latest.get("stderr"));

        // A later run replaces the latest output. The score still has its own copy.
        assertEquals("recorded", reportOne("fail"));
        int score = jdbc.queryForObject("SELECT id FROM scoring_history WHERE check_run_id = ?", Integer.class, run);
        mockMvc.perform(get("/v2/scoring/history/competition/{c}/{id}/output", competitionId, score))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stdout").value("file1\uFFFDfile2\uFFFD"))
            .andExpect(jsonPath("$.stderr").value("warning\uFFFDline"));
    }

    @Test
    void aReplayedOrOlderRunChangesNothing() throws Exception {
        Map<String, Object> first = outcome("pass");
        report(List.of(first)).andExpect(jsonPath("$.results[0].status").value("recorded"));
        report(List.of(first)).andExpect(jsonPath("$.results[0].status").value("unchanged"));

        Map<String, Object> older = new java.util.HashMap<>(outcome("fail"));
        older.put("started_at", Instant.now().minusSeconds(3600).toString());
        report(List.of(older)).andExpect(jsonPath("$.results[0].status").value("unchanged"));
        assertEquals(2.0, currentPoints());
    }

    @Test
    void refusalsAreOneByOne() throws Exception {
        int notEnrolled = fixture.competitor(fixture.school(), null);
        Map<String, Object> stranger = new java.util.HashMap<>(outcome("pass"));
        stranger.put("competitor_id", notEnrolled);
        Map<String, Object> unknownCheck = new java.util.HashMap<>(outcome("pass"));
        unknownCheck.put("check_id", E2EFixture.MISSING_ID);

        report(List.of(stranger, unknownCheck, outcome("pass")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.results[0].status").value("refused"))
            .andExpect(jsonPath("$.results[1].status").value("refused"))
            .andExpect(jsonPath("$.results[2].status").value("recorded"));
    }

    @Test
    void aJudgesPointsHoldUntilReleasedAndReleaseRecordsTheLatestRun() throws Exception {
        assertEquals("recorded", reportOne("pass"));
        setPoints(1.5).andExpect(status().isOk()).andExpect(jsonPath("$.held_by").value("admin"));
        assertEquals(1.5, currentPoints());

        report(List.of(outcome("fail")))
            .andExpect(jsonPath("$.results[0].status").value("held"))
            .andExpect(jsonPath("$.results[0].message").value("Held by admin"));
        assertEquals(1.5, currentPoints());
        mockMvc.perform(get(BASE + "/check-runs", competitionId))
            .andExpect(jsonPath("$.holds[0].held_by").value("admin"));

        release().andExpect(status().isOk()).andExpect(jsonPath("$.recorded.points_given").value(0.0));
        assertEquals(0.0, currentPoints());
        release().andExpect(status().isNotFound());
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE action IN ('SCORE_HELD', 'SCORE_RELEASED')"
            + " AND competition_id = ?", Integer.class, competitionId) >= 2);
    }

    @Test
    void aScoreSentWithAPersonalKeyHoldsACheckedCriterion() throws Exception {
        String personalKey = createPersonalApiKey(competitionId);
        mockMvc.perform(post("/v2/scoring/history").header("X-API-KEY", personalKey).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("competition_id", competitionId, "competitor_id", competitorId,
                    "criteria_id", criterionId, "points", 1))))
            .andExpect(status().isCreated());

        assertEquals("held", reportOne("pass"));
        assertEquals(1.0, currentPoints());
    }

    @Test
    void auditRecordsOneEventPerNewHoldAndRelease() throws Exception {
        String personalKey = createPersonalApiKey(competitionId);
        mockMvc.perform(post("/v2/scoring/history").header("X-API-KEY", personalKey).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("competition_id", competitionId, "competitor_id", competitorId,
                    "criteria_id", criterionId, "points", 1))))
            .andExpect(status().isCreated());
        release().andExpect(status().isOk());

        String path = "/v2/scoring/history/competition/{c}";
        int score = idOf(mockMvc.perform(post(path, competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("competitor_id", competitorId, "criteria_id", criterionId, "points", 1))))
            .andExpect(status().isCreated()));
        release().andExpect(status().isOk());
        mockMvc.perform(post(path + "/{id}/corrections", competitionId, score).contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("points", 1.5)))).andExpect(status().isCreated());
        release().andExpect(status().isOk());
        setPoints(1).andExpect(status().isOk());
        setPoints(2).andExpect(status().isOk());
        release().andExpect(status().isOk());

        for (String action : List.of("SCORE_HELD", "SCORE_RELEASED")) {
            assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM audit_event WHERE competition_id = ? AND action = ?",
                Integer.class, competitionId, action), action);
        }
    }

    @Test
    void agentsRecordAfterTheEndTimeUntilClosedAndTheChartFollows() throws Exception {
        endCompetitionAnHourAgo();
        assertEquals("recorded", reportOne("pass"));

        // The personal-key endpoint keeps its window: start to end.
        String personalKey = createPersonalApiKey(competitionId);
        mockMvc.perform(post("/v2/scoring/history").header("X-API-KEY", personalKey).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("competition_id", competitionId, "competitor_id", competitorId,
                    "criteria_id", criterionId, "points", 1))))
            .andExpect(status().isBadRequest());

        // Viewers who see unpublished results see past the end time while agent scoring is open.
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/history", competitionId))
            .andExpect(jsonPath("$.competitors[0].total_score").value(2.0));
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/criteria", competitionId))
            .andExpect(jsonPath("$.competitors[0].criteria[?(@.criterion_id==" + criterionId + ")].points").value(2.0));

        mockMvc.perform(post(BASE + "/agent-scoring/close", competitionId)).andExpect(status().isOk());
        entityManager.clear();
        assignment(agentKey).andExpect(jsonPath("$.competition.scoring_open").value(false));
        report(List.of(outcome("fail")))
            .andExpect(jsonPath("$.results[0].status").value("refused"))
            .andExpect(jsonPath("$.results[0].message").value("Agent scoring is closed"));
        setPoints(1.0).andExpect(status().isConflict());
        mockMvc.perform(post(BASE + "/agent-scoring/close", competitionId)).andExpect(status().isConflict());
        // Closed after the end time: the chart still shows the score recorded before closing.
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/history", competitionId))
            .andExpect(jsonPath("$.competitors[0].total_score").value(2.0));

        mockMvc.perform(post(BASE + "/agent-scoring/reopen", competitionId)).andExpect(status().isOk());
        entityManager.clear();
        assertEquals("recorded", reportOne("fail"));
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE action IN "
            + "('AGENT_SCORING_CLOSED', 'AGENT_SCORING_REOPENED') AND competition_id = ?", Integer.class, competitionId) == 2);
    }

    @Test
    void closingBeforeTheEndTimeIsRefused() throws Exception {
        mockMvc.perform(post(BASE + "/agent-scoring/close", competitionId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("end time or later")));
    }

    @Test
    void reportsUseCurrentPublicationAndClosureEvenWhenTheEarlierStateIsCached() throws Exception {
        assertEquals("recorded", reportOne("pass"));
        // Keep the open competition in the persistence context, as it is when authorization precedes a wait.
        jdbc.update("UPDATE competition SET publish_scores = true WHERE id = ?", competitionId);
        assertEquals("unchanged", reportOne("fail"));
        assertEquals(2.0, currentPoints());
        jdbc.update("UPDATE competition SET publish_scores = false, agent_scoring_closed_at = now() WHERE id = ?",
            competitionId);
        assertEquals("refused", reportOne("fail"));
        assertEquals(2.0, currentPoints());
    }

    @Test
    void publishedScoresStoreRunsButRecordNothing() throws Exception {
        assertEquals("recorded", reportOne("pass"));
        setPoints(1.0).andExpect(status().isOk());
        sql("UPDATE competition SET publish_scores = true WHERE id = ?", competitionId);

        assertEquals("unchanged", reportOne("fail"));
        assertEquals(1.0, currentPoints());
        mockMvc.perform(get(BASE + "/check-runs", competitionId))
            .andExpect(jsonPath("$.agent_scores_record").value(false))
            .andExpect(jsonPath("$.runs[0].outcome").value("fail"));
        release().andExpect(status().isConflict());

        sql("UPDATE competition SET publish_scores = false WHERE id = ?", competitionId);
        release().andExpect(status().isOk()).andExpect(jsonPath("$.recorded.points_given").value(0.0));
    }

    @Test
    void disablingTheAgentRevokingItsKeyOrRemovingItsRoleStopsItAtOnce() throws Exception {
        mockMvc.perform(put(BASE + "/agents/{agentId}", competitionId, agentId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("enabled", false))))
            .andExpect(status().isOk());
        entityManager.clear();
        assignment(agentKey).andExpect(status().isForbidden());

        mockMvc.perform(put(BASE + "/agents/{agentId}", competitionId, agentId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("enabled", true, "allowed_addresses", List.of("192.0.2.0/24")))))
            .andExpect(status().isOk());
        entityManager.clear();
        assignment(agentKey).andExpect(status().isForbidden());
        mockMvc.perform(put(BASE + "/agents/{agentId}", competitionId, agentId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("allowed_addresses", List.of("127.0.0.0/8")))))
            .andExpect(status().isOk());
        entityManager.clear();
        assignment(agentKey).andExpect(status().isOk());

        sql("""
            DELETE FROM user_role WHERE user_id = (SELECT user_id FROM scoring_agent WHERE id = ?)""", agentId);
        assignment(agentKey).andExpect(status().isForbidden());

        sql("UPDATE api_key SET revoked_at = now() WHERE user_id = (SELECT user_id FROM scoring_agent WHERE id = ?)", agentId);
        assignment(agentKey).andExpect(status().isUnauthorized());
    }

    @Test
    void aRenewedKeyRetiresTheOldOneOnceUsed() throws Exception {
        String newKey = body(mockMvc.perform(post(BASE + "/agents/{agentId}/key", competitionId, agentId))
            .andExpect(status().isCreated())).get("key").asText();
        assignment(agentKey).andExpect(status().isOk());
        assignment(newKey).andExpect(status().isOk());
        assignment(agentKey).andExpect(status().isUnauthorized());
    }

    @Test
    void savingAPatternGoCantCompileIsRefused() throws Exception {
        int other = checkedCriterion(1.0);
        mockMvc.perform(post(BASE + "/checks", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("criterion_id", other, "script_id", scriptId, "target_host_id", hostId,
                    "transport", "local", "match_rule", "regex", "expected_output", "(?=look)ahead"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("RE2")));
    }

    @Test
    void manualCriteriaGetNoCheckAndEachCriterionOnlyOne() throws Exception {
        int manual = createCriterionLinkedToCompetition(competitionId, 1.0);
        Map<String, Object> check = Map.of("criterion_id", manual, "script_id", scriptId, "target_host_id", hostId,
            "transport", "local", "match_rule", "exit_code");
        mockMvc.perform(post(BASE + "/checks", competitionId).contentType(MediaType.APPLICATION_JSON).content(json(check)))
            .andExpect(status().isBadRequest());
        Map<String, Object> second = new java.util.HashMap<>(check);
        second.put("criterion_id", criterionId);
        mockMvc.perform(post(BASE + "/checks", competitionId).contentType(MediaType.APPLICATION_JSON).content(json(second)))
            .andExpect(status().isConflict());
    }

    @Test
    void deletesRefuseWhileInUseAndNeverDeleteScores() throws Exception {
        assertEquals("recorded", reportOne("pass"));

        mockMvc.perform(delete(BASE + "/scripts/{id}", competitionId, scriptId)).andExpect(status().isConflict());
        mockMvc.perform(delete(BASE + "/target-hosts/{id}", competitionId, hostId)).andExpect(status().isConflict());
        mockMvc.perform(delete(BASE + "/agents/{id}", competitionId, agentId)).andExpect(status().isConflict());
        mockMvc.perform(delete(BASE + "/checks/{id}", competitionId, checkId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("recorded scores")));
        assertEquals(1, rowsFromCheck());

        // Unused rows go.
        int spare = idOf(mockMvc.perform(post(BASE + "/scripts", competitionId).contentType(MediaType.APPLICATION_JSON)
            .content(json(Map.of("name", "spare", "interpreter", "sh", "body", "true")))));
        mockMvc.perform(delete(BASE + "/scripts/{id}", competitionId, spare)).andExpect(status().isOk());
    }

    @Test
    void aCriterionWithACheckCanNotBeDeleted() throws Exception {
        mockMvc.perform(delete("/v2/scoring/criteria/{id}", criterionId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("is tested by 1 scoring check(s)")));
    }

    @Test
    void anAgentsAccountIsChangedOnlyThroughItsAgent() throws Exception {
        String username = "agent-" + competitionId + "-lab";
        int userId = jdbc.queryForObject("SELECT id FROM \"user\" WHERE username = ?", Integer.class, username);
        String competitionName = jdbc.queryForObject("SELECT name FROM competition WHERE id = ?", String.class,
            competitionId);
        String account = "User '" + username + "' is the account of scoring agent 'lab' in competition '"
            + competitionName + "'.";

        mockMvc.perform(delete("/v2/user/{id}", userId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(account + " Delete the agent on the competition admin page instead."));
        mockMvc.perform(put("/v2/user/{id}", userId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("username", unique("renamed"), "full_name", "Agent", "email", username + "@agents.invalid"))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(account + " Rename the agent instead."));
        mockMvc.perform(put("/v2/user/{id}", userId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("username", username, "full_name", "Lab agent", "email", username + "@agents.invalid"))))
            .andExpect(status().isOk());

        mockMvc.perform(delete(BASE + "/checks/{id}", competitionId, checkId)).andExpect(status().isOk());
        mockMvc.perform(delete(BASE + "/agents/{id}", competitionId, agentId)).andExpect(status().isOk());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM \"user\" WHERE id = ?", Integer.class, userId));
    }

    @Test
    void aCompetitionWithOnlyCheckSetupCanBeDeleted() throws Exception {
        mockMvc.perform(delete(BASE + "/checks/{id}", competitionId, checkId)).andExpect(status().isOk());
        mockMvc.perform(delete(BASE + "/agents/{id}", competitionId, agentId)).andExpect(status().isOk());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM \"user\" WHERE username = ?", Integer.class,
            "agent-" + competitionId + "-lab"));

        mockMvc.perform(delete("/v2/competition/{id}", competitionId)).andExpect(status().isOk());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM script WHERE competition_id = ?", Integer.class,
            competitionId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_host WHERE competition_id = ?", Integer.class,
            competitionId));
    }

    @Test
    void aCompetitorWithOnlyErrorRunsCanBeDeleted() throws Exception {
        assertEquals("unchanged", reportOne("error"));
        mockMvc.perform(delete("/v2/competitor/{id}", competitorId)).andExpect(status().isOk());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_check_run WHERE competitor_id = ?",
            Integer.class, competitorId));
    }

    /** Spec 0041: commits its data (setUp's included), as the purge's own transactions can't see the test's. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void thePurgeRemovesTheAgentItsAccountAndTheCheckSetup() throws Exception {
        CommittedPurgeData data = new CommittedPurgeData(jdbc, purgeDeletedData);
        data.competition(competitionId);
        data.criterion(criterionId);
        data.school(jdbc.queryForObject("""
            SELECT pd.school_id FROM competitor c JOIN personal_data pd ON pd.id = c.personal_data_id WHERE c.id = ?""",
            Integer.class, competitorId));
        try {
            assertEquals("recorded", reportOne("pass"));
            setPoints(1.0).andExpect(status().isOk());
            jdbc.update("""
                UPDATE competition SET start_time = now() - interval '2 days', end_time = now() - interval '1 day',
                       score_showtime = NULL, publish_scores = true WHERE id = ?""", competitionId);
            mockMvc.perform(post("/v2/competition/{id}/archive", competitionId)).andExpect(status().isOk());
            String name = jdbc.queryForObject("SELECT name FROM competition WHERE id = ?", String.class, competitionId);
            mockMvc.perform(delete("/v2/competition/{id}", competitionId).param("competition_name", name))
                .andExpect(status().isOk());
            jdbc.update("UPDATE competition SET deleted_at = now() - interval '91 days' WHERE id = ?", competitionId);

            purgeDeletedData.purge();

            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM \"user\" WHERE username = ?", Integer.class,
                "agent-" + competitionId + "-lab"));
            for (String table : List.of("scoring_agent", "scoring_check", "script", "scoring_host", "scoring_hold",
                "scoring_history", "competition")) {
                String column = table.equals("competition") ? "id" : "competition_id";
                assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + column + " = ?",
                    Integer.class, competitionId), table);
            }
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_check_run WHERE check_id = ?",
                Integer.class, checkId));
        } finally {
            data.cleanUp();
        }
    }

    /**
     * Spec 0041: a judge's score opened a hold, the score was deleted and the purge removed the deleted row. The
     * competition has no scores left, so it is removed outright, its hold with it.
     */
    @Test
    void aCompetitionWithAHoldButNoScoresIsDeletedOutright() throws Exception {
        setPoints(1.0).andExpect(status().isOk());
        int score = jdbc.queryForObject("SELECT id FROM scoring_history WHERE competition_id = ?", Integer.class,
            competitionId);
        mockMvc.perform(delete("/v2/scoring/history/competition/{c}/{id}", competitionId, score))
            .andExpect(status().isOk());
        sql("DELETE FROM scoring_history_deleted WHERE competition_id = ?", competitionId); // as the purge does
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_hold WHERE competition_id = ?",
            Integer.class, competitionId));
        mockMvc.perform(delete(BASE + "/checks/{id}", competitionId, checkId)).andExpect(status().isOk());
        mockMvc.perform(delete(BASE + "/agents/{id}", competitionId, agentId)).andExpect(status().isOk());

        mockMvc.perform(delete("/v2/competition/{id}", competitionId)).andExpect(status().isOk());

        for (String table : List.of("scoring_hold", "scoring_history_change_batch", "competition_scoring_criteria",
            "competitor_competition", "script", "scoring_host")) {
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE competition_id = ?",
                Integer.class, competitionId), table);
        }
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM competition WHERE id = ?", Integer.class,
            competitionId));
    }

    @Test
    void aCompetitorsOwnAgentRunsTheirChecksWithoutAgentButAChecksAgentWins() throws Exception {
        JsonNode second = body(mockMvc.perform(post(BASE + "/agents", competitionId)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "booth"))))
            .andExpect(status().isCreated()));
        int boothId = second.get("agent").get("id").asInt();
        String boothKey = second.get("key").get("key").asText();
        int pinnedCriterion = checkedCriterion(1.0);
        int pinned = idOf(mockMvc.perform(post(BASE + "/checks", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("criterion_id", pinnedCriterion, "script_id", scriptId, "target_host_id", hostId,
                    "agent_id", agentId, "transport", "ssh", "match_rule", "exit_code"))))
            .andExpect(status().isCreated()));

        mockMvc.perform(put(BASE + "/competitor-agents/{competitorId}", competitionId, competitorId)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("agent_id", boothId))))
            .andExpect(status().isOk());
        mockMvc.perform(get(BASE + "/competitor-variables", competitionId))
            .andExpect(jsonPath("$[?(@.competitor_id==" + competitorId + ")].agent_id").value(boothId));

        // The check without an agent moved to the competitor's agent; the pinned one stayed.
        assignment(boothKey)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.checks.length()").value(1))
            .andExpect(jsonPath("$.checks[0].id").value(checkId))
            .andExpect(jsonPath("$.checks[0].targets[0].competitor_id").value(competitorId));
        assignment(agentKey)
            .andExpect(jsonPath("$.checks.length()").value(1))
            .andExpect(jsonPath("$.checks[0].id").value(pinned));
        assertEquals("refused", reportOne("pass"));

        mockMvc.perform(delete(BASE + "/agents/{id}", competitionId, boothId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("is the default agent of 1 competitor(s)")));

        // null returns the competitor to the default agent.
        mockMvc.perform(put(BASE + "/competitor-agents/{competitorId}", competitionId, competitorId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"agent_id\": null}"))
            .andExpect(status().isOk());
        assertEquals("recorded", reportOne("pass"));
        mockMvc.perform(delete(BASE + "/agents/{id}", competitionId, boothId)).andExpect(status().isOk());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE action = 'COMPETITOR_AGENT_CHANGED' "
            + "AND competition_id = ?", Integer.class, competitionId));
    }

    private JsonNode registerAgent(Map<String, Object> body) throws Exception {
        return body(mockMvc.perform(post(BASE + "/agents", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(body)))
            .andExpect(status().isCreated()));
    }

    @ParameterizedTest
    @EnumSource(AgentMode.class)
    void aWaitingReportUsesTheAssignmentInEffectAfterItGetsTheScoreLock(AgentMode mode) throws Exception {
        JsonNode replacement = registerAgent(Map.of("name", "replacement"));
        int nextId = replacement.get("agent").get("id").asInt();
        jdbc.update("UPDATE scoring_check SET agent_mode = ?, agent_id = ? WHERE id = ?",
            mode.value(), mode == AgentMode.AGENT ? agentId : null, checkId);
        assignment(agentKey).andExpect(jsonPath("$.checks[0].id").value(checkId));

        // Make the reassignment visible exactly when the score lock returns. All rows stay in the
        // rollback-only transaction, and no sleep or thread scheduling determines the result.
        doAnswer(invocation -> {
            invocation.callRealMethod();
            switch (mode) {
                case AGENT -> jdbc.update("UPDATE scoring_check SET agent_id = ? WHERE id = ?", nextId, checkId);
                case COMPETITION_DEFAULT -> {
                    jdbc.update("UPDATE scoring_agent SET is_default = false WHERE id = ?", agentId);
                    jdbc.update("UPDATE scoring_agent SET is_default = true WHERE id = ?", nextId);
                }
                case COMPETITOR_DEFAULT -> jdbc.update("""
                        UPDATE competitor_competition SET agent_id = ?
                        WHERE competition_id = ? AND competitor_id = ?""", nextId, competitionId, competitorId);
            }
            return null;
        }).doCallRealMethod().when(scoreLocks).lockAll(eq(competitionId), anyCollection());

        report(List.of(outcome("pass"))).andExpect(status().isOk())
            .andExpect(jsonPath("$.results[0].status").value("refused"))
            .andExpect(jsonPath("$.results[0].message").value(containsString("another agent")));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM scoring_check_run WHERE check_id = ?",
            Integer.class, checkId));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM scoring_history WHERE competition_id = ?",
            Integer.class, competitionId));
        agentKey = replacement.get("key").get("key").asText();
        assignment(agentKey).andExpect(jsonPath("$.checks[0].id").value(checkId));
        assertEquals("recorded", reportOne("pass"));
    }

    @Test
    void aRenamedAgentKeepsWorkingAndTheChangedSettingsApply() throws Exception {
        mockMvc.perform(put(BASE + "/agents/{id}", competitionId, agentId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "lab2", "round_interval_seconds", 60, "concurrency", 4))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value("lab2"))
            .andExpect(jsonPath("$.username").value("agent-" + competitionId + "-lab2"))
            .andExpect(jsonPath("$.is_default").value(true));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM \"user\" WHERE username = ?", Integer.class,
            "agent-" + competitionId + "-lab2"));
        // Every request of this test shares one persistence context, which still holds the key owner's old
        // name (UsernameRefJpaEntity); a real request starts with a fresh one.
        entityManager.flush();
        entityManager.clear();

        assignment(agentKey)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.agent.name").value("lab2"))
            .andExpect(jsonPath("$.agent.round_interval_seconds").value(60))
            .andExpect(jsonPath("$.agent.concurrency").value(4));
        assertEquals("recorded", reportOne("pass"));

        // Another agent's name is taken.
        registerAgent(Map.of("name", "other"));
        mockMvc.perform(put(BASE + "/agents/{id}", competitionId, agentId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", "other"))))
            .andExpect(status().isConflict());
        assertTrue(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE action = 'USER_RENAMED' "
            + "AND details ->> 'username' = ?", Integer.class, "agent-" + competitionId + "-lab2") == 1);
    }

    @Test
    void theDefaultAgentRunsTheCompetitionDefaultChecksAndCanBeChangedButNotDeleted() throws Exception {
        JsonNode second = registerAgent(Map.of("name", "booth", "competitor_ids", List.of(competitorId)));
        int boothId = second.get("agent").get("id").asInt();
        String boothKey = second.get("key").get("key").asText();
        assertFalse(second.get("agent").get("is_default").asBoolean());
        assertEquals(competitorId, second.get("agent").get("competitor_ids").get(0).asInt());

        // The setUp check uses the competitor's default agent: now booth.
        assignment(boothKey).andExpect(jsonPath("$.checks[0].id").value(checkId));
        assignment(agentKey).andExpect(jsonPath("$.checks.length()").value(0));

        // Set to the competition's default, it goes back to lab whatever the competitor's agent is.
        mockMvc.perform(put(BASE + "/checks/{id}", competitionId, checkId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("script_id", scriptId, "target_host_id", hostId, "transport", "ssh",
                    "match_rule", "regex", "expected_output", "^team{{team}}$", "agent_mode", "competition_default"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.agent_mode").value("competition_default"));
        assignment(agentKey).andExpect(jsonPath("$.checks[0].id").value(checkId));
        assignment(boothKey).andExpect(jsonPath("$.checks.length()").value(0));

        // The default can't be deleted while booth exists; making booth the default moves the check.
        mockMvc.perform(delete(BASE + "/agents/{id}", competitionId, agentId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("is the competition's default agent")));
        mockMvc.perform(put(BASE + "/agents/{id}/default", competitionId, boothId)).andExpect(status().isOk());
        mockMvc.perform(get(BASE + "/agents", competitionId))
            .andExpect(jsonPath("$[?(@.id==" + boothId + ")].is_default").value(true))
            .andExpect(jsonPath("$[?(@.id==" + agentId + ")].is_default").value(false));
        assignment(boothKey).andExpect(jsonPath("$.checks[0].id").value(checkId));

        // An agent named on a check that isn't in agent mode is refused.
        mockMvc.perform(put(BASE + "/checks/{id}", competitionId, checkId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("script_id", scriptId, "target_host_id", hostId, "transport", "ssh",
                    "match_rule", "exit_code", "agent_mode", "competition_default", "agent_id", agentId))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("agent_id: only with agent_mode agent"));

        // An empty competitor list frees booth's competitor.
        mockMvc.perform(put(BASE + "/agents/{id}", competitionId, boothId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("competitor_ids", List.of()))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitor_ids.length()").value(0));
    }

    @Test
    void aCheckedCriterionCanNotBecomeManual() throws Exception {
        mockMvc.perform(put("/v2/scoring/criteria/{id}", criterionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", unique("checked"), "is_manual", true, "total_points", 2.0))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", containsString("so it can't be manual")));
    }

    @Test
    void aCompetitorAgentMustBeEnrolledAndTheAgentExist() throws Exception {
        int notEnrolled = fixture.competitor(fixture.school(), null);
        mockMvc.perform(put(BASE + "/competitor-agents/{competitorId}", competitionId, notEnrolled)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("agent_id", agentId))))
            .andExpect(status().isNotFound());
        mockMvc.perform(put(BASE + "/competitor-agents/{competitorId}", competitionId, competitorId)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("agent_id", E2EFixture.MISSING_ID))))
            .andExpect(status().isNotFound());
    }

    @Test
    void aLocalCheckNeedsNoTargetHostButAnSshCheckDoes() throws Exception {
        int localCriterion = checkedCriterion(1.0);
        mockMvc.perform(post(BASE + "/checks", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("criterion_id", localCriterion, "script_id", scriptId, "transport", "ssh",
                    "match_rule", "exit_code"))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("target_host_id: is required for ssh checks"));
        int local = idOf(mockMvc.perform(post(BASE + "/checks", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("criterion_id", localCriterion, "script_id", scriptId, "transport", "local",
                    "match_rule", "contains", "expected_output", "team{{team}}"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.target_host_id").value(org.hamcrest.Matchers.nullValue())));

        assignment(agentKey)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.checks[?(@.id==" + local + ")].target_host").value(org.hamcrest.Matchers.contains(
                (Object) null)))
            .andExpect(jsonPath("$.checks[?(@.id==" + local + ")].targets[0].address").value(
                org.hamcrest.Matchers.contains((Object) null)))
            .andExpect(jsonPath("$.checks[?(@.id==" + local + ")].targets[0].expected_output").value("team7"));
        mockMvc.perform(get(BASE + "/check-runs", competitionId)).andExpect(status().isOk());
    }

    @Test
    void anotherCompetitionsIdsAreNotFound() throws Exception {
        int other = fixture.competition();
        mockMvc.perform(delete(BASE + "/scripts/{id}", other, scriptId)).andExpect(status().isNotFound());
        mockMvc.perform(get(BASE + "/checks", other)).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void setupChangesAreAuditedWithTheScriptHash() throws Exception {
        String sha = jdbc.queryForObject("SELECT sha256 FROM script WHERE id = ?", String.class, scriptId);
        List<String> actions = jdbc.queryForList("""
            SELECT action FROM audit_event WHERE competition_id = ? ORDER BY id""", String.class, competitionId);
        assertTrue(actions.containsAll(List.of("COMPETITOR_VARIABLES_CHANGED", "TARGET_HOST_CREATED",
            "CHECK_SCRIPT_CREATED", "SCORING_AGENT_REGISTERED", "SCORING_CHECK_CREATED")), actions.toString());
        assertEquals(1, jdbc.queryForObject("""
            SELECT COUNT(*) FROM audit_event WHERE competition_id = ? AND action = 'CHECK_SCRIPT_CREATED'
              AND details ->> 'sha256' = ?""", Integer.class, competitionId, sha));
    }

    @Test
    void aUserWithoutTheKeysSeesNothing() throws Exception {
        fixture.noRolesUser();
        mockMvc.perform(get(BASE + "/check-runs", competitionId)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                    .user(E2EFixture.NO_ROLES_USER)))
            .andExpect(status().isForbidden());
        mockMvc.perform(get(BASE + "/scripts", competitionId)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                    .user(E2EFixture.NO_ROLES_USER)))
            .andExpect(status().isForbidden());
    }

    @Test
    void anOrganiserRegistersAgentsWithoutRecordingScoresAndPamRefusalsKeepTheirStatus() throws Exception {
        int userId = fixture.noRolesUser();
        jdbc.update("INSERT INTO user_role (user_id, role_id, competition_id) SELECT ?, id, ? FROM role WHERE name = 'organiser'",
            userId, competitionId);
        var organiser = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
            .user(E2EFixture.NO_ROLES_USER);

        mockMvc.perform(post(BASE + "/agents", competitionId).with(organiser)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "organisers"))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.agent.username").value("agent-" + competitionId + "-organisers"));
        // The setUp agent's account name is taken: PAM refuses it, and the answer is 409, not 500.
        mockMvc.perform(post(BASE + "/agents", competitionId).with(organiser)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("name", "lab"))))
            .andExpect(status().isConflict());
    }

    @Test
    void theAgentListShowsKeysWithoutSecrets() throws Exception {
        mockMvc.perform(get(BASE + "/agents", competitionId))
            .andExpect(jsonPath("$[0].keys[0].key_prefix").exists())
            .andExpect(jsonPath("$[0].keys[*].key").value(not(hasItem(agentKey))));
    }

    // Spec 0035

    private Map<String, Object> outcomeWithRun(String outcome, UUID runId, String stderr) {
        return Map.of("run_id", runId.toString(), "check_id", checkId, "competitor_id", competitorId,
            "started_at", Instant.now().toString(), "duration_ms", 120, "outcome", outcome,
            "stdout", "team7\n", "stderr", stderr);
    }

    /** A user who holds only these keys, globally, through a new role. */
    private String userWithOnly(String... keys) {
        fixture.noRolesUser();
        Integer roleId = jdbc.queryForObject(
            "INSERT INTO role (name, is_system, assignable_scope) VALUES (?, false, 'global') RETURNING id",
            Integer.class, unique("only"));
        for (String key : keys) {
            jdbc.update("INSERT INTO role_permission (role_id, permission_id) SELECT ?, id FROM permission WHERE key = ?",
                roleId, key);
        }
        jdbc.update("INSERT INTO user_role (user_id, role_id) SELECT id, ? FROM \"user\" WHERE username = ?",
            roleId, E2EFixture.NO_ROLES_USER);
        return E2EFixture.NO_ROLES_USER;
    }

    @Test
    void anAgentScoreKeepsItsRunAndTheChecksTabShowsTheRecordedScore() throws Exception {
        UUID first = UUID.randomUUID();
        report(List.of(outcomeWithRun("pass", first, "warning: slow\n"))).andExpect(status().isOk());
        Map<String, Object> row = jdbc.queryForMap("""
            SELECT id, result, result_stderr, check_run_id FROM scoring_history
            WHERE scoring_check_id = ? ORDER BY id DESC LIMIT 1""", checkId);
        assertEquals("team7\n", row.get("result"));
        assertEquals("warning: slow\n", row.get("result_stderr"));
        assertEquals(first, row.get("check_run_id"));

        // The judge sets 1 point from the run on screen; the run said 2.
        mockMvc.perform(put(BASE + "/competitor/{competitorId}/criteria/{criterionId}/hold", competitionId,
                competitorId, criterionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("points", 1.0, "run_id", first.toString(), "reason", "wrong page"))))
            .andExpect(status().isOk());
        Map<String, Object> held = jdbc.queryForMap("""
            SELECT result, check_run_id, reason FROM scoring_history
            WHERE competition_id = ? AND competitor_id = ? AND scoring_criteria_id = ? ORDER BY id DESC LIMIT 1""",
            competitionId, competitorId, criterionId);
        assertEquals("team7\n", held.get("result"));
        assertEquals(first, held.get("check_run_id"));
        assertEquals("wrong page", held.get("reason"));

        mockMvc.perform(get(BASE + "/check-runs", competitionId))
            .andExpect(jsonPath("$.runs[0].points").value(2.0))
            .andExpect(jsonPath("$.scores[?(@.criterion_id == " + criterionId + ")].points").value(hasItem(1.0)))
            .andExpect(jsonPath("$.scores[?(@.criterion_id == " + criterionId + ")].recorded_by").value(hasItem("admin")));

        // A newer run arrives (held, so it records nothing); Set points for the old one is refused.
        report(List.of(outcomeWithRun("fail", UUID.randomUUID(), ""))).andExpect(status().isOk());
        mockMvc.perform(put(BASE + "/competitor/{competitorId}/criteria/{criterionId}/hold", competitionId,
                competitorId, criterionId).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("points", 1.5, "run_id", first.toString()))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(
                "A newer run arrived for this check. Look at its output and set the points again."));
    }

    @Test
    void theChecksTabShowsScoresOnlyToViewersOfTheHistory() throws Exception {
        reportOne("pass");
        String viewer = userWithOnly("VIEW_SCORING_CHECKS");

        mockMvc.perform(get(BASE + "/check-runs", competitionId)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(viewer)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.runs[0].points").value(2.0))
            .andExpect(jsonPath("$.scores").doesNotExist());
    }

    @Test
    void aCorrectionShowsTheAgentsOutputAndTheOutputNeedsTheChecksKey() throws Exception {
        report(List.of(outcomeWithRun("pass", UUID.randomUUID(), "stderr line"))).andExpect(status().isOk());
        int agentRow = jdbc.queryForObject("SELECT id FROM scoring_history WHERE scoring_check_id = ? ORDER BY id DESC LIMIT 1",
            Integer.class, checkId);
        int correction = idOf(mockMvc.perform(post("/v2/scoring/history/competition/{c}/{id}/corrections",
                competitionId, agentRow).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("points", 1.0, "reason", "partly works"))))
            .andExpect(status().isCreated()));

        mockMvc.perform(get("/v2/scoring/history/competition/{c}", competitionId).param("criteria_id", String.valueOf(criterionId)))
            .andExpect(jsonPath("$.content[?(@.id == " + correction + ")].output_score_id").value(hasItem(agentRow)))
            .andExpect(jsonPath("$.content[?(@.id == " + correction + ")].reason").value(hasItem("partly works")));
        mockMvc.perform(get("/v2/scoring/history/competition/{c}/{id}/output", competitionId, correction))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.based_on_score_id").value(agentRow))
            .andExpect(jsonPath("$.stdout").value("team7\n"))
            .andExpect(jsonPath("$.stderr").value("stderr line"))
            .andExpect(jsonPath("$.stderr_stored").value(true));

        // Deleting and restoring keep the output.
        mockMvc.perform(delete("/v2/scoring/history/competition/{c}/{id}", competitionId, correction))
            .andExpect(status().isOk());
        mockMvc.perform(get("/v2/scoring/history/competition/{c}/{id}/output", competitionId, correction))
            .andExpect(jsonPath("$.stderr").value("stderr line"));
        mockMvc.perform(post("/v2/scoring/history/competition/{c}/restore", competitionId)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("ids", List.of(correction)))))
            .andExpect(status().isOk());
        mockMvc.perform(get("/v2/scoring/history/competition/{c}/{id}/output", competitionId, agentRow))
            .andExpect(jsonPath("$.stderr").value("stderr line"));

        String historyOnly = userWithOnly("VIEW_SCORING_HISTORY");
        mockMvc.perform(get("/v2/scoring/history/competition/{c}/{id}/output", competitionId, correction)
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(historyOnly)))
            .andExpect(status().isForbidden());
    }
}
