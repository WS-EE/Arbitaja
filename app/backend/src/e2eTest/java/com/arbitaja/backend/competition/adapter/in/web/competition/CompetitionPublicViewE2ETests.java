package com.arbitaja.backend.competition.adapter.in.web.competition;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.competition.adapter.in.web.CompetitionWebE2EBase;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.request.CompetitionUpsertRequest;
import com.arbitaja.backend.competition.adapter.in.web.competitor.dto.request.CompetitorUpsertRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0015: competitions are public, so they show each competitor only by the name their
 * public display type allows, and the organizer's username only to viewers with VIEW_USERS.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class CompetitionPublicViewE2ETests extends CompetitionWebE2EBase {

    private static final int ALIAS_ONLY = 3;

    private Integer competitionId;
    private String alias;
    private String fullName;

    @BeforeEach
    void createCompetitionWithAliasOnlyCompetitor() throws Exception {
        CompetitionUpsertRequest competition = new CompetitionUpsertRequest(
            unique("public_view"), futureTimestamp(1), futureTimestamp(5), futureTimestamp(4), false, adminId());
        String created = mockMvc.perform(post("/v2/competition").with(user("admin"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(competition)))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        competitionId = objectMapper.readTree(created).get("id").asInt();

        alias = unique("berry");
        fullName = unique("Mari Maasikas");
        CompetitorUpsertRequest competitor = new CompetitorUpsertRequest(
            alias, ALIAS_ONLY, null, fullName, unique("mari") + "@example.com", fixture.school(), competitionId, null);
        mockMvc.perform(post("/v2/competitor").with(user("admin"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(competitor)))
            .andExpect(status().isCreated());
    }

    @Test
    void anonymousViewerSeesOnlyTheDisplayName() throws Exception {
        mockMvc.perform(get("/v2/competition/{id}", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitors[0].display_name").value(alias))
            .andExpect(jsonPath("$.competitors[0].full_name").value(nullValue()))
            .andExpect(jsonPath("$.competitors[0].alias").value(nullValue()))
            .andExpect(jsonPath("$.organizer.full_name").exists())
            .andExpect(jsonPath("$.organizer.username").value(nullValue()));
    }

    @Test
    void anonymousListHidesPersonalDataToo() throws Exception {
        mockMvc.perform(get("/v2/competition").param("search", "public_view").param("size", "100"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[*].competitors[*].full_name").value(
                org.hamcrest.Matchers.everyItem(nullValue())))
            .andExpect(jsonPath("$.content[*].organizer.username").value(
                org.hamcrest.Matchers.everyItem(nullValue())));
    }

    @Test
    void loggedInUserWithoutKeysSeesThePublicView() throws Exception {
        fixture.noRolesUser();
        mockMvc.perform(get("/v2/competition/{id}", competitionId).with(user(E2EFixture.NO_ROLES_USER)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitors[0].full_name").value(nullValue()))
            .andExpect(jsonPath("$.organizer.username").value(nullValue()));
    }

    @Test
    void adminSeesFullNameAliasAndOrganizerUsername() throws Exception {
        mockMvc.perform(get("/v2/competition/{id}", competitionId).with(user("admin")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.competitors[0].display_name").value(alias))
            .andExpect(jsonPath("$.competitors[0].full_name").value(fullName))
            .andExpect(jsonPath("$.competitors[0].alias").value(alias))
            .andExpect(jsonPath("$.organizer.username").value("admin"));
    }
}
