package com.arbitaja.backend.scoring.adapter.in.web.history;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.scoring.adapter.in.web.ScoringWebE2EBase;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.request.AddScoringHistoryRequest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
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

    private static final String API_KEY_HEADER = "X-API-KEY";
    private String apiKey;

    @org.junit.jupiter.api.BeforeEach
    void createKey() throws Exception {
        apiKey = createPersonalApiKey(null);
    }

    @Test
    void recordScoreSuccess() throws Exception {
        ensureFirstCompetitionIsActive();
        Integer criterionId = createCriterionLinkedToCompetition(50.0);

        AddScoringHistoryRequest request = new AddScoringHistoryRequest(
            firstCompetitionId(), firstCompetitorId(), criterionId, 25.0
        );

        mockMvc.perform(post("/v2/scoring/history")
                .header(API_KEY_HEADER, apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.points_given").value(25.0))
            .andExpect(jsonPath("$.competitor_id").value(firstCompetitorId()))
            .andExpect(jsonPath("$.competition_id").value(firstCompetitionId()));

        Integer adminId = jdbc.queryForObject("SELECT id FROM \"user\" WHERE username = 'admin'", Integer.class);
        Integer addedBy = jdbc.queryForObject(
            "SELECT added_by_user_id FROM scoring_history ORDER BY id DESC LIMIT 1", Integer.class);
        org.junit.jupiter.api.Assertions.assertEquals(adminId, addedBy);
    }

    @Test
    void recordScoreWithUnknownKeyReturnsUnauthorized() throws Exception {
        mockMvc.perform(post("/v2/scoring/history")
                .header(API_KEY_HEADER, "arb_not-a-real-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AddScoringHistoryRequest(
                    firstCompetitionId(), firstCompetitorId(), 1, 10.0))))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("The API key is unknown, revoked or expired"));
    }

    @Test
    void keyLimitedToAnotherCompetitionReturnsForbidden() throws Exception {
        ensureFirstCompetitionIsActive();
        Integer criterionId = createCriterionLinkedToCompetition(50.0);
        Integer otherCompetition = jdbc.queryForObject(
            "INSERT INTO competition (name, start_time, end_time) VALUES ('other', now(), now() + interval '1 day') RETURNING id",
            Integer.class);
        String limitedKey = createPersonalApiKey(otherCompetition);

        mockMvc.perform(post("/v2/scoring/history")
                .header(API_KEY_HEADER, limitedKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AddScoringHistoryRequest(
                    firstCompetitionId(), firstCompetitorId(), criterionId, 10.0))))
            .andExpect(status().isForbidden());
    }

    @Test
    void recordScoreOutOfRangeReturns400() throws Exception {
        Integer criterionId = createCriterionLinkedToCompetition(50.0);

        AddScoringHistoryRequest request = new AddScoringHistoryRequest(
            firstCompetitionId(), firstCompetitorId(), criterionId, 51.0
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
        Integer criterionId = createCriterionLinkedToCompetition(50.0);

        AddScoringHistoryRequest request = new AddScoringHistoryRequest(
            99999, firstCompetitorId(), criterionId, 10.0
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
            firstCompetitionId(), firstCompetitorId(), 1, 10.0
        );

        mockMvc.perform(post("/v2/scoring/history")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isUnauthorized());
    }
}
