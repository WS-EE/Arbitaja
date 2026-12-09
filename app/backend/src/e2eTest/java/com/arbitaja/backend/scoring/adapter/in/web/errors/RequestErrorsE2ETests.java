package com.arbitaja.backend.scoring.adapter.in.web.errors;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.scoring.adapter.in.web.ScoringWebE2EBase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0002, problem 4: Spring's own request errors keep their 4xx status in every module, in the
 * {error, message} shape, instead of the module handlers' 500.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class RequestErrorsE2ETests extends ScoringWebE2EBase {

    private ResultActions recordRaw(String json) throws Exception {
        return mockMvc.perform(post("/v2/scoring/history")
            .header("X-API-KEY", createPersonalApiKey(null))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
    }

    private static void expectInvalidInput(ResultActions result, String message) throws Exception {
        result.andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Invalid input"))
            .andExpect(jsonPath("$.message").value(message));
    }

    @Test
    void malformedJsonIs400() throws Exception {
        expectInvalidInput(recordRaw("{\"points\": 3,"), "The request body is not valid JSON");
    }

    @Test
    void aWronglyTypedFieldIs400NamingTheField() throws Exception {
        expectInvalidInput(recordRaw("{\"competition_id\": 1, \"competitor_id\": 1, \"criteria_id\": 1, \"points\": \"ten\"}"),
            "Field 'points' has an invalid value");
    }

    /** Spec 0002, problem 1: bean validation runs and names every missing field by its JSON name. */
    @Test
    void missingFieldsAre400NamingTheFields() throws Exception {
        expectInvalidInput(recordRaw("{}"), "competition_id: must not be null; competitor_id: must not be null; "
            + "criteria_id: must not be null; points: must not be null");
    }

    @Test
    void aSignupUsernameMustBeSavableLater() throws Exception {
        expectInvalidInput(mockMvc.perform(post("/v2/signup").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\": \"J\u00fcri Tamm\", \"password\": \"long-enough-pw\", "
                    + "\"full_name\": \"J\u00fcri Tamm\", \"email\": \"juri@example.com\"}")),
            "username: may contain only the letters A-Z and a-z, digits, '.', '_' and '-'");
    }

    @Test
    void aWronglyTypedPathValueIs400() throws Exception {
        expectInvalidInput(mockMvc.perform(get("/v2/competition/abc")), "Invalid value for 'id': expected a number");
        expectInvalidInput(mockMvc.perform(get("/v2/scoring/criteria/abc")), "Invalid value for 'id': expected a number");
    }

    @Test
    void aMissingQueryParameterIs400() throws Exception {
        expectInvalidInput(mockMvc.perform(get("/v2/competition/by-name")), "Required parameter 'name' is missing");
    }

    @Test
    void anUnknownSortPropertyIs400InEveryModule() throws Exception {
        expectInvalidInput(mockMvc.perform(get("/v2/competition").param("sort", "bogus")), "Can't sort by 'bogus'");
        expectInvalidInput(mockMvc.perform(get("/v2/scoring/criteria").param("sort", "bogus")), "Can't sort by 'bogus'");
        expectInvalidInput(mockMvc.perform(get("/v2/user").param("sort", "bogus")), "Can't sort by 'bogus'");
    }

    @Test
    void anUnsupportedMethodIs405AndHidesClassNames() throws Exception {
        mockMvc.perform(delete("/v2/scoring/history"))
            .andExpect(status().isMethodNotAllowed())
            .andExpect(jsonPath("$.error").value("Method Not Allowed"))
            .andExpect(jsonPath("$.message").value(not(containsString("Exception"))));
    }
}
