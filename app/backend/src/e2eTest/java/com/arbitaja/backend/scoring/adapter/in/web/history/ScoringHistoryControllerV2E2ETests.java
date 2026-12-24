package com.arbitaja.backend.scoring.adapter.in.web.history;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.scoring.adapter.in.web.ScoringWebE2EBase;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.request.AddScoringHistoryRequest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin") // sets up criteria and the admin's personal key through the API
class ScoringHistoryControllerV2E2ETests extends ScoringWebE2EBase {

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private static final String API_KEY_HEADER = "X-API-KEY";
    private String apiKey;
    private int competitionId;
    private int competitorId;

    @org.junit.jupiter.api.BeforeEach
    void createCompetitionAndKey() throws Exception {
        E2EFixture.ActiveCompetition competition = fixture.activeCompetition();
        competitionId = competition.competitionId();
        competitorId = competition.competitorId();
        apiKey = createPersonalApiKey(null);
    }

    @Test
    void recordScoreSuccess() throws Exception {
        Integer criterionId = createCriterionLinkedToCompetition(competitionId, 50.0);

        AddScoringHistoryRequest request = new AddScoringHistoryRequest(
            competitionId, competitorId, criterionId, 25.0
        );

        mockMvc.perform(post("/v2/scoring/history")
                .header(API_KEY_HEADER, apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.points_given").value(25.0))
            .andExpect(jsonPath("$.competitor_id").value(competitorId))
            .andExpect(jsonPath("$.competition_id").value(competitionId));

        Integer adminId = jdbc.queryForObject("SELECT id FROM \"user\" WHERE username = 'admin'", Integer.class);
        Integer addedBy = jdbc.queryForObject(
            "SELECT added_by_user_id FROM scoring_history WHERE competition_id = ?", Integer.class, competitionId);
        org.junit.jupiter.api.Assertions.assertEquals(adminId, addedBy);
    }

    @Test
    void recordScoreWithUnknownKeyReturnsUnauthorized() throws Exception {
        mockMvc.perform(post("/v2/scoring/history")
                .header(API_KEY_HEADER, "arb_not-a-real-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AddScoringHistoryRequest(
                    competitionId, competitorId, 1, 10.0))))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("The API key is unknown, revoked or expired"));
    }

    @Test
    void keyLimitedToAnotherCompetitionReturnsForbidden() throws Exception {
        Integer criterionId = createCriterionLinkedToCompetition(competitionId, 50.0);
        Integer otherCompetition = fixture.competition();
        String limitedKey = createPersonalApiKey(otherCompetition);

        mockMvc.perform(post("/v2/scoring/history")
                .header(API_KEY_HEADER, limitedKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AddScoringHistoryRequest(
                    competitionId, competitorId, criterionId, 10.0))))
            .andExpect(status().isForbidden());
    }

    @Test
    void recordScoreOutOfRangeReturns400() throws Exception {
        Integer criterionId = createCriterionLinkedToCompetition(competitionId, 50.0);

        AddScoringHistoryRequest request = new AddScoringHistoryRequest(
            competitionId, competitorId, criterionId, 51.0
        );

        mockMvc.perform(post("/v2/scoring/history")
                .header(API_KEY_HEADER, apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Invalid input"));
    }

    @Test
    void recordScoreForNonexistentCompetitionReturns404() throws Exception {
        Integer criterionId = createCriterionLinkedToCompetition(competitionId, 50.0);

        AddScoringHistoryRequest request = new AddScoringHistoryRequest(
            E2EFixture.MISSING_ID, competitorId, criterionId, 10.0
        );

        mockMvc.perform(post("/v2/scoring/history")
                .header(API_KEY_HEADER, apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isNotFound());
    }

    @Test
    void recordScoreWithoutApiKeyReturnsUnauthorized() throws Exception {
        AddScoringHistoryRequest request = new AddScoringHistoryRequest(
            competitionId, competitorId, 1, 10.0
        );

        mockMvc.perform(post("/v2/scoring/history")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void recordScoreWhilePublishedReturnsConflict() throws Exception {
        Integer criterionId = createCriterionLinkedToCompetition(competitionId, 50.0);
        // Criterion creation now reads the competition. Discard its cached state before the JDBC update.
        entityManager.flush();
        entityManager.clear();
        jdbc.update("UPDATE competition SET publish_scores = true WHERE id = ?", competitionId);
        String name = jdbc.queryForObject("SELECT name FROM competition WHERE id = ?", String.class, competitionId);

        mockMvc.perform(post("/v2/scoring/history")
                .header(API_KEY_HEADER, apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AddScoringHistoryRequest(
                    competitionId, competitorId, criterionId, 10.0))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Scores of competition '" + name
                + "' are published. Turn off Publish Scores before changing scores."));

        Integer rows = jdbc.queryForObject(
            "SELECT count(*) FROM scoring_history WHERE competition_id = ?", Integer.class, competitionId);
        org.junit.jupiter.api.Assertions.assertEquals(0, rows);
    }

    @Test
    void recordScoreInArchivedCompetitionKeepsArchivedMessage() throws Exception {
        Integer criterionId = createCriterionLinkedToCompetition(competitionId, 50.0);
        // Criterion creation now reads the competition. Discard its cached state before the JDBC update.
        entityManager.flush();
        entityManager.clear();
        jdbc.update("UPDATE competition SET publish_scores = true, archived_at = now() WHERE id = ?", competitionId);

        mockMvc.perform(post("/v2/scoring/history")
                .header(API_KEY_HEADER, apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AddScoringHistoryRequest(
                    competitionId, competitorId, criterionId, 10.0))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Competition is archived"));
    }
}
