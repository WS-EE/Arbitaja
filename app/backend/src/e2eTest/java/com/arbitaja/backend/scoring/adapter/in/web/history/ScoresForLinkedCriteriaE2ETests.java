package com.arbitaja.backend.scoring.adapter.in.web.history;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.scoring.adapter.in.web.ScoringWebE2EBase;
import com.arbitaja.backend.scoring.adapter.in.web.criterion.dto.request.ScoringCriterionUpsertRequest;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.request.AddScoringHistoryRequest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0017: only scores for criteria linked to the competition are recorded and counted, so the
 * score chart and the per-criterion table always show the same total.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class ScoresForLinkedCriteriaE2ETests extends ScoringWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private String apiKey;

    @BeforeEach
    void setUp() throws Exception {
        ensureFirstCompetitionIsActive();
        apiKey = createPersonalApiKey(null);
    }

    private org.springframework.test.web.servlet.ResultActions record(int criterionId, double points) throws Exception {
        return mockMvc.perform(post("/v2/scoring/history")
            .header("X-API-KEY", apiKey)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(
                new AddScoringHistoryRequest(firstCompetitionId(), firstCompetitorId(), criterionId, points))));
    }

    @Test
    void scoreForCriterionNotLinkedToTheCompetitionIs404() throws Exception {
        int criterionId = createCriterionLinkedToCompetition(10.0);
        mockMvc.perform(delete("/v2/scoring/criteria/{c}/competitions/{comp}", criterionId, firstCompetitionId()))
            .andExpect(status().isOk());

        record(criterionId, 5.0)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value(
                "Scoring criterion " + criterionId + " is not part of competition " + firstCompetitionId()));
    }

    @Test
    void negativePointsAreRefusedEvenWithoutATotal() throws Exception {
        int criterionId = createCriterionLinkedToCompetition(10.0);
        entityManager.flush();
        jdbc.update("UPDATE scoring_criteria SET total_points = NULL WHERE id = ?", criterionId);
        entityManager.clear(); // the criterion is cached in this transaction

        record(criterionId, -50.0)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Points given can't be negative"));
    }

    @Test
    void chartTotalMatchesTableAfterUnlinkingAScoredCriterion() throws Exception {
        int kept = createCriterionLinkedToCompetition(10.0);
        int unlinked = createCriterionLinkedToCompetition(10.0);
        record(kept, 7.0).andExpect(status().isCreated());
        record(unlinked, 4.0).andExpect(status().isCreated());

        mockMvc.perform(delete("/v2/scoring/criteria/{c}/competitions/{comp}", unlinked, firstCompetitionId()))
            .andExpect(status().isOk());

        assertEquals(tableTotal(), chartTotal(), 1e-9);
    }

    @Test
    void loweringATotalBelowARecordedScoreIs409() throws Exception {
        int criterionId = createCriterionLinkedToCompetition(10.0);
        record(criterionId, 8.0).andExpect(status().isCreated());
        String name = jdbc.queryForObject("SELECT name FROM scoring_criteria WHERE id = ?", String.class, criterionId);

        ScoringCriterionUpsertRequest lower = new ScoringCriterionUpsertRequest(
            name, "desc", true, 5.0, false, "expected", false, 0, null, null, null);
        mockMvc.perform(put("/v2/scoring/criteria/{id}", criterionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(lower)))
            .andExpect(status().isConflict());
    }

    private double chartTotal() throws Exception {
        JsonNode body = objectMapper.readTree(mockMvc.perform(
                get("/v2/scoring/dashboard/competition/{id}/history", firstCompetitionId()))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString());
        for (JsonNode competitor : body.get("competitors")) {
            if (competitor.get("competitor_id").asInt() == firstCompetitorId()) {
                return competitor.get("total_score").asDouble();
            }
        }
        throw new AssertionError("competitor not on the chart");
    }

    private double tableTotal() throws Exception {
        JsonNode body = objectMapper.readTree(mockMvc.perform(
                get("/v2/scoring/dashboard/competition/{id}/criteria/competitor/{c}", firstCompetitionId(), firstCompetitorId()))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString());
        double sum = 0;
        for (JsonNode criterion : body.get("criteria")) {
            sum += criterion.get("points").asDouble();
        }
        return sum;
    }
}
