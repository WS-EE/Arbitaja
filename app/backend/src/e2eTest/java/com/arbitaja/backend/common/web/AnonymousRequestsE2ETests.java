package com.arbitaja.backend.common.web;

import com.arbitaja.backend.ArbitajaBackendApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0002, problem 2: without a login, a guarded endpoint answers 401 "Authentication required" in
 * every module, also on public paths where the request reaches the permission aspect.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class AnonymousRequestsE2ETests {

    @Autowired
    private MockMvc mockMvc;

    private static void expect401(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    void creatingACompetitionWithoutLoginIs401() throws Exception {
        expect401(mockMvc.perform(post("/v2/competition").contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\": \"anonymous\", \"start_time\": 0, \"end_time\": 1, \"organizer_id\": 1}")));
    }

    @Test
    void approvingASignupWithoutLoginIs401() throws Exception {
        expect401(mockMvc.perform(post("/v2/signup/signup/1/approve").contentType(MediaType.APPLICATION_JSON).content("{}")));
    }

    @Test
    void perCriterionResultsWithoutLoginAre401() throws Exception {
        expect401(mockMvc.perform(get("/v2/scoring/dashboard/competition/1/criteria")));
    }
}
