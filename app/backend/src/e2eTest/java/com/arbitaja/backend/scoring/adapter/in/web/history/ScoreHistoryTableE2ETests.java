package com.arbitaja.backend.scoring.adapter.in.web.history;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.scoring.adapter.in.web.ScoringWebE2EBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0024 parts 1 and 2: the history table, adding in the app, corrections (append-only), deleting and
 * restoring scores, the published lock, and who may do what.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class ScoreHistoryTableE2ETests extends ScoringWebE2EBase {

    private static final String BASE = "/v2/scoring/history/competition/{competitionId}";

    @Autowired
    private JdbcTemplate jdbc;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private int competitionId;
    private int competitorId;
    private int criterionId;

    @BeforeEach
    void setUp() throws Exception {
        E2EFixture.ActiveCompetition competition = fixture.activeCompetition();
        competitionId = competition.competitionId();
        competitorId = competition.competitorId();
        criterionId = createCriterionLinkedToCompetition(competitionId, 10.0);
    }

    private ResultActions add(double points) throws Exception {
        return mockMvc.perform(post(BASE, competitionId).contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of(
                "competitor_id", competitorId, "criteria_id", criterionId, "points", points))));
    }

    private int addAndGetId(double points) throws Exception {
        String body = add(points).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asInt();
    }

    private ResultActions correct(int scoreId, double points) throws Exception {
        return mockMvc.perform(post(BASE + "/{id}/corrections", competitionId, scoreId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("points", points))));
    }

    /** The competitor's sum of the Criteria rows. */
    private double criteriaSum() throws Exception {
        String body = mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/criteria", competitionId))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        double sum = 0;
        for (JsonNode competitor : objectMapper.readTree(body).get("competitors")) {
            if (competitor.get("competitor_id").asInt() == competitorId) {
                for (JsonNode criterion : competitor.get("criteria")) {
                    sum += criterion.get("points").asDouble();
                }
            }
        }
        return sum;
    }

    /** The competitor's last total on the chart. */
    private double chartLastTotal() throws Exception {
        String body = mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/history", competitionId))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        for (JsonNode competitor : objectMapper.readTree(body).get("competitors")) {
            if (competitor.get("competitor_id").asInt() == competitorId) {
                return competitor.get("total_score").asDouble();
            }
        }
        return 0;
    }

    private void publish() {
        entityManager.flush();
        jdbc.update("UPDATE competition SET publish_scores = true WHERE id = ?", competitionId);
        entityManager.clear();
    }

    private void grant(String role) {
        int userId = fixture.noRolesUser();
        jdbc.update("INSERT INTO user_role (user_id, role_id, competition_id) SELECT ?, id, ? FROM role WHERE name = ?",
            userId, competitionId, role);
    }

    @Test
    void addingInTheAppFollowsTheApiRulesAndShowsInTheTable() throws Exception {
        int id = addAndGetId(4);
        add(11).andExpect(status().isBadRequest());

        mockMvc.perform(get(BASE, competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[0].id").value(id))
            .andExpect(jsonPath("$.content[0].points").value(4.0))
            .andExpect(jsonPath("$.content[0].current").value(true))
            .andExpect(jsonPath("$.content[0].recorded_by").value("admin"))
            .andExpect(jsonPath("$.totalElements").value(1));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_event WHERE action = 'SCORE_ADDED_IN_APP' AND competition_id = ?",
            Integer.class, competitionId));
    }

    @Test
    void aCorrectionAddsARowThatReplacesTheOldOneEverywhere() throws Exception {
        int original = addAndGetId(4);

        String body = correct(original, 7).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int correction = objectMapper.readTree(body).get("id").asInt();

        Map<String, Object> old = jdbc.queryForMap("SELECT points_given, created_at FROM scoring_history WHERE id = ?", original);
        Map<String, Object> row = jdbc.queryForMap(
            "SELECT points_given, created_at, replaces_id, corrected_at FROM scoring_history WHERE id = ?", correction);
        assertEquals(4.0, ((Number) old.get("points_given")).doubleValue());
        assertEquals(old.get("created_at"), row.get("created_at"));
        assertEquals(original, row.get("replaces_id"));

        // Only the last row of the chain counts: table, Criteria rows, chart.
        mockMvc.perform(get(BASE, competitionId))
            .andExpect(jsonPath("$.content[*].id").value(not(hasItem(original))))
            .andExpect(jsonPath("$.content[0].replaces_id").value(original));
        mockMvc.perform(get(BASE, competitionId).param("replaced", "true"))
            .andExpect(jsonPath("$.content[*].id").value(hasItem(original)));
        assertEquals(7.0, criteriaSum());
        assertEquals(7.0, chartLastTotal());

        // A row is replaced once; the criterion-total check sees the corrected value.
        correct(original, 6).andExpect(status().isConflict());
        mockMvc.perform(get(BASE + "/changes", competitionId))
            .andExpect(jsonPath("$.content[0].kind").value("CORRECTED"))
            .andExpect(jsonPath("$.content[0].old_points").value(4.0))
            .andExpect(jsonPath("$.content[0].new_points").value(7.0));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_event WHERE action = 'SCORE_CORRECTED' AND competition_id = ?",
            Integer.class, competitionId));
    }

    @Test
    void publishedScoresCanNotBeCorrectedOrDeleted() throws Exception {
        int id = addAndGetId(4);
        publish();

        correct(id, 5).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(
            org.hamcrest.Matchers.containsString("Turn off Publish Scores before changing scores.")));
        mockMvc.perform(delete(BASE + "/{id}", competitionId, id)).andExpect(status().isConflict());
    }

    @Test
    void deletingARowTakesItsChainAndRestoringBringsItBack() throws Exception {
        int first = addAndGetId(3);
        int second = addAndGetId(5);
        int correction = objectMapper.readTree(correct(second, 6).andReturn().getResponse().getContentAsString())
            .get("id").asInt();

        mockMvc.perform(delete(BASE + "/{id}", competitionId, correction))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.matched").value(1))
            .andExpect(jsonPath("$.removed.length()").value(2))
            .andExpect(jsonPath("$.now_current.id").value(first));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_history WHERE id IN (?, ?)",
            Integer.class, second, correction));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_history_deleted WHERE id IN (?, ?)",
            Integer.class, second, correction));
        assertEquals(3.0, criteriaSum());
        assertEquals(3.0, chartLastTotal());

        mockMvc.perform(get(BASE, competitionId).param("deleted", "true"))
            .andExpect(jsonPath("$.content[*].id").value(hasItem(correction)));
        mockMvc.perform(post(BASE + "/restore", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("ids", List.of(correction)))))
            .andExpect(status().isOk());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_history WHERE id IN (?, ?)",
            Integer.class, second, correction));
        assertEquals(6.0, criteriaSum());
        mockMvc.perform(get(BASE + "/changes", competitionId))
            .andExpect(jsonPath("$.content[*].kind").value(hasItem("DELETED")))
            .andExpect(jsonPath("$.content[*].kind").value(hasItem("RESTORED")));
    }

    @Test
    void deletedScoresStillKeepWhatTheyReferToUntilThePurge() throws Exception {
        int id = addAndGetId(4);
        int userId = fixture.noRolesUser();
        jdbc.update("UPDATE scoring_history SET added_by_user_id = ? WHERE id = ?", userId, id);
        mockMvc.perform(delete(BASE + "/{id}", competitionId, id)).andExpect(status().isOk());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_history WHERE id = ?", Integer.class, id));

        // A restore puts the row back with its foreign keys, so none of them may be gone by then.
        mockMvc.perform(delete("/v2/user/{id}", userId)).andExpect(status().isConflict());
        mockMvc.perform(delete("/v2/competitor/{id}", competitorId)).andExpect(status().isConflict());
        mockMvc.perform(delete("/v2/scoring/criteria/{id}", criterionId)).andExpect(status().isConflict());
        mockMvc.perform(delete("/v2/competition/{id}", competitionId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message", org.hamcrest.Matchers.containsString("Archive it first")));
        mockMvc.perform(post(BASE + "/restore", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("ids", List.of(id)))))
            .andExpect(status().isOk());
    }

    private ResultActions setMaximum(int maximum) throws Exception {
        String name = jdbc.queryForObject("SELECT name FROM scoring_criteria WHERE id = ?", String.class, criterionId);
        return mockMvc.perform(put("/v2/scoring/criteria/{id}", criterionId).contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("name", name, "total_points", maximum, "is_manual", true))));
    }

    @Test
    void deletionCannotExposeAnExcessiveScoreFromAnOlderDatabase() throws Exception {
        addAndGetId(9);
        int latest = addAndGetId(3);
        jdbc.update("UPDATE scoring_criteria SET total_points = 4 WHERE id = ?", criterionId);
        mockMvc.perform(delete(BASE + "/{id}", competitionId, latest)).andExpect(status().isConflict());
    }

    @Test
    void restorationCannotExposeAnExcessiveScoreFromAnOlderDatabase() throws Exception {
        int first = addAndGetId(9);
        mockMvc.perform(delete(BASE + "/{id}", competitionId, first)).andExpect(status().isOk());
        addAndGetId(1); // The earlier score can still count at a public cutoff before this score.
        jdbc.update("UPDATE scoring_criteria SET total_points = 2 WHERE id = ?", criterionId);
        mockMvc.perform(post(BASE + "/restore", competitionId).contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("ids", List.of(first))))).andExpect(status().isConflict());
    }

    @Test
    void earlierScoresCanCountAgainAfterDeletion() throws Exception {
        addAndGetId(9);
        int latest = addAndGetId(3);
        setMaximum(4).andExpect(status().isConflict());
        mockMvc.perform(delete(BASE + "/{id}", competitionId, latest)).andExpect(status().isOk());
        assertEquals(9, criteriaSum());
    }

    @Test
    void theMaximumProtectsRestorableScoresButNotReplacedRows() throws Exception {
        int first = addAndGetId(9);
        mockMvc.perform(delete(BASE + "/{id}", competitionId, first)).andExpect(status().isOk());
        setMaximum(2).andExpect(status().isConflict());
        mockMvc.perform(post(BASE + "/restore", competitionId).contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("ids", List.of(first))))).andExpect(status().isOk());
        assertEquals(9, criteriaSum());
        correct(first, 2).andExpect(status().isCreated());
        setMaximum(2).andExpect(status().isOk());
    }

    @Test
    void deletingByFilterChecksTheCount() throws Exception {
        addAndGetId(1);
        addAndGetId(2);
        mockMvc.perform(get(BASE + "/summary", competitionId))
            .andExpect(jsonPath("$.count").value(2));

        String name = jdbc.queryForObject("SELECT name FROM competition WHERE id = ?", String.class, competitionId);
        mockMvc.perform(delete(BASE, competitionId).param("expected_count", "2"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(delete(BASE, competitionId).param("expected_count", "2").param("competition_name", "wrong"))
            .andExpect(status().isConflict());
        mockMvc.perform(delete(BASE, competitionId).param("expected_count", "5").param("competition_name", name))
            .andExpect(status().isConflict());
        mockMvc.perform(delete(BASE, competitionId).param("expected_count", "2").param("competition_name", name))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.matched").value(2))
            .andExpect(jsonPath("$.removed.length()").value(2));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_history WHERE competition_id = ?",
            Integer.class, competitionId));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_event WHERE action = 'SCORES_DELETED' AND competition_id = ?",
            Integer.class, competitionId));
    }

    @Test
    void aJudgeAddsAndCorrectsButDoesNotDelete() throws Exception {
        int id = addAndGetId(4);
        grant("judge");
        var judge = user(E2EFixture.NO_ROLES_USER);

        mockMvc.perform(get(BASE, competitionId).with(judge)).andExpect(status().isOk());
        mockMvc.perform(post(BASE + "/{id}/corrections", competitionId, id).with(judge)
                .contentType(MediaType.APPLICATION_JSON).content("{\"points\": 5}"))
            .andExpect(status().isCreated());
        mockMvc.perform(delete(BASE + "/{id}", competitionId, id).with(judge)).andExpect(status().isForbidden());
    }

    @Test
    void anOrganiserSeesTheHistoryButDoesNotChangeIt() throws Exception {
        int id = addAndGetId(4);
        grant("organiser");
        var organiser = user(E2EFixture.NO_ROLES_USER);

        mockMvc.perform(get(BASE, competitionId).with(organiser)).andExpect(status().isOk());
        mockMvc.perform(post(BASE, competitionId).with(organiser).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "competitor_id", competitorId, "criteria_id", criterionId, "points", 1))))
            .andExpect(status().isForbidden());
        mockMvc.perform(post(BASE + "/{id}/corrections", competitionId, id).with(organiser)
                .contentType(MediaType.APPLICATION_JSON).content("{\"points\": 5}"))
            .andExpect(status().isForbidden());
        mockMvc.perform(delete(BASE + "/{id}", competitionId, id).with(organiser)).andExpect(status().isForbidden());
    }

    @Test
    void aRowOfAnotherCompetitionIsNotFound() throws Exception {
        int id = addAndGetId(4);
        int other = fixture.competition();

        correct(id, 5).andExpect(status().isCreated());
        mockMvc.perform(post(BASE + "/{id}/corrections", other, id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"points\": 5}"))
            .andExpect(status().isNotFound());
        mockMvc.perform(delete(BASE + "/{id}", other, id)).andExpect(status().isNotFound());
    }

    @Test
    void anApiKeyAloneIsNotEnough() throws Exception {
        String key = createPersonalApiKey(null);

        mockMvc.perform(get(BASE, competitionId).with(anonymous()).header("X-API-KEY", key))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void theTablePagesThrough1500ScoresAndMarksEachRow() throws Exception {
        int adminId = jdbc.queryForObject("SELECT id FROM \"user\" WHERE username = 'admin'", Integer.class);
        // 1500 scores inside the competition's time, the newest a second ago, and one before its start.
        jdbc.update("""
            INSERT INTO scoring_history (competitor_id, competition_id, scoring_criteria_id, points_given, created_at,
                                         added_by_user_id)
            SELECT ?, ?, ?, g % 10, now() - make_interval(secs => g), ? FROM generate_series(1, 1500) g""",
            competitorId, competitionId, criterionId, adminId);
        jdbc.update("""
            INSERT INTO scoring_history (competitor_id, competition_id, scoring_criteria_id, points_given, created_at,
                                         added_by_user_id)
            VALUES (?, ?, ?, 1, now() - interval '2 hours', ?)""", competitorId, competitionId, criterionId, adminId);

        mockMvc.perform(get(BASE, competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1501))
            .andExpect(jsonPath("$.totalPages").value(31))
            .andExpect(jsonPath("$.content.length()").value(50))
            .andExpect(jsonPath("$.content[0].current").value(true))
            .andExpect(jsonPath("$.content[0].outside_competition_time").value(false))
            .andExpect(jsonPath("$.content[1].current").value(false));
        mockMvc.perform(get(BASE, competitionId).param("page", "30"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content.length()").value(1))
            .andExpect(jsonPath("$.content[0].outside_competition_time").value(true))
            .andExpect(jsonPath("$.content[0].current").value(false));
        int otherCriterion = createCriterionLinkedToCompetition(competitionId, 10.0);
        mockMvc.perform(get(BASE, competitionId).param("criteria_id", String.valueOf(otherCriterion)))
            .andExpect(jsonPath("$.totalElements").value(0));
        assertEquals(criteriaSum(), chartLastTotal());
    }

    @Test
    void someoneCompetingSeesNoHistoryOrChecksThereEvenAsAdmin() throws Exception {
        int userId = fixture.noRolesUser();
        jdbc.update("UPDATE competitor SET user_id = ? WHERE id = ?", userId, competitorId);
        jdbc.update("INSERT INTO user_role (user_id, role_id) SELECT ?, id FROM role WHERE name = 'admin'", userId);
        var competing = user(E2EFixture.NO_ROLES_USER);

        mockMvc.perform(get(BASE, competitionId).with(competing)).andExpect(status().isForbidden());
        mockMvc.perform(get("/v2/scoring/competition/{id}/checks", competitionId).with(competing))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/v2/scoring/competition/{id}/agents", competitionId).with(competing))
            .andExpect(status().isForbidden());
        // The admin role still works in a competition they don't compete in.
        mockMvc.perform(get(BASE, fixture.competition()).with(competing)).andExpect(status().isOk());
    }

    @Test
    void aRefusedAuditRowTakesTheChangeWithIt() throws Exception {
        int id = addAndGetId(4);
        entityManager.flush();
        // Rolled back with the test, like the rest of its data.
        jdbc.execute("""
            CREATE FUNCTION e2e_refuse_score_corrected() RETURNS trigger LANGUAGE plpgsql AS $$
            BEGIN RAISE EXCEPTION 'e2e: audit refused'; END $$""");
        jdbc.execute("""
            CREATE TRIGGER e2e_refuse_score_corrected BEFORE INSERT ON audit_event FOR EACH ROW
            WHEN (NEW.action = 'SCORE_CORRECTED') EXECUTE FUNCTION e2e_refuse_score_corrected()""");

        correct(id, 7).andExpect(status().is5xxServerError());

        // The correction and its audit row share one transaction: the refused row aborted it, so the
        // correction can't commit. PostgreSQL now refuses every statement in it until the rollback.
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataAccessException.class,
            () -> jdbc.queryForObject("SELECT 1", Integer.class));
    }

    @Test
    void filtersSayWhichCriteriaAreManual() throws Exception {
        // The checks setup offers only criteria that aren't manual (spec 0030); organisers read them here.
        int manualId = createCriterionLinkedToCompetition(competitionId, 5.0);
        // createCriterionLinkedToCompetition makes manual criteria; set both explicitly.
        jdbc.update("UPDATE scoring_criteria SET is_manual = true WHERE id = ?", manualId);
        jdbc.update("UPDATE scoring_criteria SET is_manual = false WHERE id = ?", criterionId);

        JsonNode filters = objectMapper.readTree(mockMvc.perform(get(BASE + "/filters", competitionId))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        Map<Integer, Boolean> manual = new java.util.HashMap<>();
        for (JsonNode criterion : filters.get("criteria")) {
            manual.put(criterion.get("id").asInt(), criterion.get("is_manual").asBoolean());
        }
        org.assertj.core.api.Assertions.assertThat(manual).containsEntry(manualId, true).containsEntry(criterionId, false);
        for (JsonNode competitor : filters.get("competitors")) {
            org.assertj.core.api.Assertions.assertThat(competitor.path("is_manual").isMissingNode()
                || competitor.get("is_manual").isNull()).isTrue();
        }
    }

    @Test
    void reasonsShowOnTheRowsAndInScoreChanges() throws Exception {
        int id = addAndGetId(4);
        String deleted = mockMvc.perform(delete(BASE + "/{id}", competitionId, id).param("reason", " sent twice "))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String batchId = objectMapper.readTree(deleted).get("batch_id").asText();

        mockMvc.perform(get(BASE, competitionId).param("deleted", "true").param("batch_id", batchId))
            .andExpect(jsonPath("$.content[0].deletion_reason").value("sent twice"));
        mockMvc.perform(post(BASE + "/restore", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("ids", List.of(id), "reason", "it was right"))))
            .andExpect(status().isOk());

        mockMvc.perform(get(BASE + "/changes", competitionId))
            .andExpect(jsonPath("$.content[?(@.kind == 'DELETED')].reason").value(hasItem("sent twice")))
            .andExpect(jsonPath("$.content[?(@.kind == 'RESTORED')].reason").value(hasItem("it was right")));
        assertEquals(1, jdbc.queryForObject("""
            SELECT COUNT(*) FROM audit_event WHERE competition_id = ? AND action = 'SCORES_RESTORED'
              AND details ->> 'reason' = 'it was right'""", Integer.class, competitionId));

        mockMvc.perform(delete(BASE + "/{id}", competitionId, id).param("reason", "x".repeat(501)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("reason: at most 500 characters"));
    }
}
