package com.arbitaja.backend.scoring.adapter.in.web;

import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.scoring.adapter.in.web.criterion.dto.request.ScoringCriterionUpsertRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public abstract class ScoringWebE2EBase {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    /** Makes the test's own rows (spec 0022); never take "the first" row of a table. */
    protected E2EFixture fixture;

    @Autowired
    void createFixture(JdbcTemplate jdbc) {
        fixture = new E2EFixture(jdbc);
    }

    /**
     * A personal API key of the logged-in (mock) user, created through the API: the only way to
     * record scores since spec 0005 phase 3.
     */
    protected String createPersonalApiKey(Integer competitionLimit) throws Exception {
        var body = objectMapper.createObjectNode().put("name", unique("e2e key"));
        if (competitionLimit != null) {
            body.put("competition_id", competitionLimit);
        }
        String response = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/v2/user/me/api-keys")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(body.toString()))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("secret").asText();
    }

    protected String unique(String prefix) {
        return E2EFixture.unique(prefix);
    }

    protected Integer createCriterionLinkedToCompetition(int competitionId, double totalPoints) throws Exception {
        ScoringCriterionUpsertRequest request = new ScoringCriterionUpsertRequest(
            unique("crit"), "desc", true, totalPoints, false, "expected", false, 0, null, null, competitionId
        );

        MvcResult result = mockMvc.perform(post("/v2/scoring/criteria")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return body.get("id").asInt();
    }
}
