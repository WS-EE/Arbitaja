package com.arbitaja.backend.scoring.adapter.in.web.dashboard;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.scoring.adapter.in.web.ScoringWebE2EBase;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.request.AddScoringHistoryRequest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The chart and the per-criterion results count the same scores for the same viewer (spec 0026):
 * both stop at the end time for viewers who see unpublished results, and publishing lifts the
 * show-time freeze for everyone else.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class ChartAndCriteriaCutoffE2ETests extends ScoringWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    private E2EFixture.ActiveCompetition competition;
    private Integer criterionA;
    private Integer criterionB;

    @BeforeEach
    void createCompetition() {
        competition = fixture.activeCompetition();
    }

    /**
     * Records A = 10, B = 5 and then A = 30, and moves the first two scores 50 minutes back, so
     * that a cutoff 30 minutes ago counts 15 points and no cutoff counts 35.
     */
    private void recordScoresAroundCutoff() throws Exception {
        criterionA = createCriterionLinkedToCompetition(competition.competitionId(), 50.0);
        criterionB = createCriterionLinkedToCompetition(competition.competitionId(), 50.0);
        String apiKey = createPersonalApiKey(competition.competitionId());
        record(apiKey, criterionA, 10.0);
        record(apiKey, criterionB, 5.0);
        record(apiKey, criterionA, 30.0);
        sql("""
            UPDATE scoring_history SET created_at = now() - interval '50 minutes'
            WHERE competition_id = ? AND id < (SELECT max(id) FROM scoring_history WHERE competition_id = ?)""",
            competition.competitionId(), competition.competitionId());
    }

    /**
     * Changes rows behind JPA's back. The test runs in one transaction, so flush what JPA still
     * holds first, and clear its cache afterwards so the next request reads the new values.
     */
    private void sql(String statement, Object... args) {
        entityManager.flush();
        jdbc.update(statement, args);
        entityManager.clear();
    }

    private void record(String apiKey, Integer criterionId, double points) throws Exception {
        AddScoringHistoryRequest request = new AddScoringHistoryRequest(
            competition.competitionId(), competition.competitorId(), criterionId, points);
        mockMvc.perform(post("/v2/scoring/history")
                .header("X-API-KEY", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated());
    }

    @Test
    @WithMockUser(username = "admin")
    void adminSeesTheSameTotalsOnTheChartAndInTheCriteriaAfterTheEndTimeMoves() throws Exception {
        recordScoresAroundCutoff();
        // The end time moved earlier after scoring, so the last score (A = 30) is after it.
        sql("""
            UPDATE competition SET end_time = now() - interval '30 minutes', score_showtime = now() - interval '40 minutes'
            WHERE id = ?""", competition.competitionId());

        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/history", competition.competitionId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitors[0].total_score").value(15.0));
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/criteria", competition.competitionId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitors[0].criteria[?(@.criterion_id==" + criterionA + ")].points").value(10.0))
            .andExpect(jsonPath("$.competitors[0].criteria[?(@.criterion_id==" + criterionB + ")].points").value(5.0));
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{competitionId}/criteria/competitor/{competitorId}",
                competition.competitionId(), competition.competitorId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.criteria[?(@.criterion_id==" + criterionA + ")].points").value(10.0));
    }

    @Test
    @WithMockUser(username = "admin")
    void publishingLiftsTheShowtimeFreezeOfThePublicChart() throws Exception {
        recordScoresAroundCutoff();
        sql("UPDATE competition SET score_showtime = now() - interval '30 minutes' WHERE id = ?",
            competition.competitionId());

        // Not published: the public chart stops at the show time.
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/history", competition.competitionId())
                .with(anonymous()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitors[0].total_score").value(15.0));

        sql("UPDATE competition SET publish_scores = true WHERE id = ?", competition.competitionId());

        // Published: everyone sees up to the end time.
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/history", competition.competitionId())
                .with(anonymous()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitors[0].total_score").value(35.0));
    }
}
