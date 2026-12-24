package com.arbitaja.backend.common.security;

import com.arbitaja.backend.ArbitajaBackendApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = ArbitajaBackendApplication.class,
    properties = {"API_DOCS_ENABLED=true", "API_DOCS_ENDPOINT=/specs/openapi"})
@AutoConfigureMockMvc
class OpenApiPathE2ETests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void onlyTheConfiguredSchemaAndSwaggerConfigurationArePublicUnderTheNewPath() throws Exception {
        mockMvc.perform(get("/specs/openapi"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.info.title").value("Arbitaja API"));
        mockMvc.perform(get("/specs/openapi/swagger-config"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.url").value("/specs/openapi"));
        for (String path : new String[]{"/api-docs", "/specs/openapi/other", "/v2/user"}) {
            mockMvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Unauthorized"));
        }
    }
}
