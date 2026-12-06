package com.arbitaja.backend.competition.adapter.in.web.competitor;

import com.arbitaja.backend.competition.adapter.util.CompetitorWebMapper;
import com.arbitaja.backend.competition.core.port.in.competitor.GetCompetitorUseCase;
import com.arbitaja.backend.competition.core.port.in.competitor.ManageCompetitorUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class CompetitorControllerV2IT {

    @Mock
    private ManageCompetitorUseCase manageCompetitorUseCase;

    @Mock
    private GetCompetitorUseCase getCompetitorUseCase;

    @Mock
    private CompetitorWebMapper mapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        CompetitorControllerV2 controller = new CompetitorControllerV2(
            manageCompetitorUseCase, getCompetitorUseCase, mapper
        );
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void deleteCompetitorReturnsSuccessMessage() throws Exception {
        mockMvc.perform(delete("/v2/competitor/5"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("Competitor deleted successfully"));

        verify(manageCompetitorUseCase).deleteCompetitor(5);
    }
}
