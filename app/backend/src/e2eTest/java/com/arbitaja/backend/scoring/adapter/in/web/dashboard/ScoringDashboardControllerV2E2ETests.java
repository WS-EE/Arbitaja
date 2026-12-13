package com.arbitaja.backend.scoring.adapter.in.web.dashboard;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.scoring.adapter.in.web.ScoringWebE2EBase;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.request.AddScoringHistoryRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class ScoringDashboardControllerV2E2ETests extends ScoringWebE2EBase {

    private E2EFixture.ActiveCompetition competition;
    private String apiKey;

    @BeforeEach
    void createCompetition() {
        competition = fixture.activeCompetition();
    }

    private void recordScore(Integer criterionId, double points) throws Exception {
        if (apiKey == null) {
            apiKey = createPersonalApiKey(null);
        }
        AddScoringHistoryRequest request = new AddScoringHistoryRequest(
            competition.competitionId(), competition.competitorId(), criterionId, points
        );
        mockMvc.perform(post("/v2/scoring/history")
                .header("X-API-KEY", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void getDashboardComputesRunningTotalAfterScoringEvents() throws Exception {
        Integer criterionA = createCriterionLinkedToCompetition(competition.competitionId(), 50.0);
        Integer criterionB = createCriterionLinkedToCompetition(competition.competitionId(), 50.0);

        recordScore(criterionA, 10.0);
        recordScore(criterionB, 5.0);
        recordScore(criterionA, 20.0);

        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/history", competition.competitionId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitors[0].total_score").value(25.0))
            .andExpect(jsonPath("$.competitors[0].results.length()").value(3));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void getCriteriaResultsForCompetitionShowsLatestPerCriterion() throws Exception {
        Integer criterionA = createCriterionLinkedToCompetition(competition.competitionId(), 50.0);
        Integer criterionB = createCriterionLinkedToCompetition(competition.competitionId(), 50.0);

        recordScore(criterionA, 10.0);
        recordScore(criterionA, 30.0);
        recordScore(criterionB, 20.0);

        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/criteria", competition.competitionId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitors[0].criteria[?(@.criterion_id==" + criterionA + ")].points").value(30.0))
            .andExpect(jsonPath("$.competitors[0].criteria[?(@.criterion_id==" + criterionB + ")].points").value(20.0));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void getCriteriaResultsForCompetitorReturnsZeroForUnscoredCriteria() throws Exception {
        Integer criterionA = createCriterionLinkedToCompetition(competition.competitionId(), 50.0);
        Integer criterionB = createCriterionLinkedToCompetition(competition.competitionId(), 50.0);

        recordScore(criterionA, 10.0);

        mockMvc.perform(get("/v2/scoring/dashboard/competition/{competitionId}/criteria/competitor/{competitorId}",
                competition.competitionId(), competition.competitorId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.criteria[?(@.criterion_id==" + criterionA + ")].points").value(10.0))
            .andExpect(jsonPath("$.criteria[?(@.criterion_id==" + criterionA + ")].recorded_by").value("admin"))
            .andExpect(jsonPath("$.criteria[?(@.criterion_id==" + criterionB + ")].points").value(0.0));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void getDashboardForUnknownCompetitionReturns404() throws Exception {
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/history", E2EFixture.MISSING_ID))
            .andExpect(status().isNotFound());
    }

    @Test
    @WithAnonymousUser
    void getDashboardHistoryIsPubliclyAccessible() throws Exception {
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/history", competition.competitionId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitors").isArray());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void getCriteriaResultsForCompetitorRefusesACompetitorOutsideTheCompetition() throws Exception {
        int outsider = fixture.competitor(competition.schoolId(), null);

        mockMvc.perform(get("/v2/scoring/dashboard/competition/{competitionId}/criteria/competitor/{competitorId}",
                competition.competitionId(), outsider))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value(
                "Competitor " + outsider + " is not assigned to competition " + competition.competitionId()));
    }
}
