package com.arbitaja.backend.competition.adapter.in.web.competition;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.competition.adapter.in.web.CompetitionWebE2EBase;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.request.CompetitionUpsertRequest;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.request.OverwriteCompetitionCompetitorsRequest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
class CompetitionControllerV2E2ETests extends CompetitionWebE2EBase {

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void getAllCompetitionsEndpointSuccess() throws Exception {
        String name = unique("listed");
        fixture.competition(name);

        mockMvc.perform(get("/v2/competition").param("search", name))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content[?(@.name=='" + name + "')]").isNotEmpty());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void getCompetitionByIdEndpointSuccess() throws Exception {
        Integer competitionId = fixture.competition();

        mockMvc.perform(get("/v2/competition/{id}", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(competitionId))
            .andExpect(jsonPath("$.name").isNotEmpty());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void getCompetitionByNameEndpointSuccess() throws Exception {
        String name = unique("by_name");
        fixture.competition(name);

        mockMvc.perform(get("/v2/competition/by-name")
                .param("name", name))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.name").value(name));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void createCompetitionEndpointSuccess() throws Exception {
        Timestamp startTime = futureTimestamp(1);
        Timestamp endTime = futureTimestamp(5);

        CompetitionUpsertRequest request = new CompetitionUpsertRequest(
            unique("comp"),
            startTime,
            endTime,
            futureTimestamp(4),
            false,
            adminId()
        );

        mockMvc.perform(post("/v2/competition")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNumber())
            .andExpect(jsonPath("$.name").value(request.name()))
            .andExpect(jsonPath("$.organizer.id").value(adminId()));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void updateCompetitionEndpointSuccess() throws Exception {
        Integer competitionId = fixture.competition();
        String newName = unique("updated_comp");

        CompetitionUpsertRequest request = new CompetitionUpsertRequest(
            newName,
            futureTimestamp(1),
            futureTimestamp(5),
            futureTimestamp(4),
            true,
            adminId()
        );

        mockMvc.perform(put("/v2/competition/{id}", competitionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(competitionId))
            .andExpect(jsonPath("$.name").value(newName));
    }

    /** Spec 0019: the server refuses bad times on create and on update, with a 400 naming the problem. */
    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void badTimesAreRefusedOnCreateAndUpdate() throws Exception {
        Integer competitionId = fixture.competition();
        Object[][] cases = {
            {null, futureTimestamp(5), null, "Start and end time are required"},
            {futureTimestamp(5), futureTimestamp(1), null, "The end time must be after the start time"},
            {futureTimestamp(1), futureTimestamp(5), futureTimestamp(6), "The score show time must be between the start and the end time"},
            {futureTimestamp(1), futureTimestamp(5), futureTimestamp(0), "The score show time must be between the start and the end time"},
        };
        for (Object[] c : cases) {
            CompetitionUpsertRequest request = new CompetitionUpsertRequest(unique("bad_times"),
                (Timestamp) c[0], (Timestamp) c[1], (Timestamp) c[2], false, adminId());
            String body = objectMapper.writeValueAsString(request);

            mockMvc.perform(post("/v2/competition").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value((String) c[3]));
            mockMvc.perform(put("/v2/competition/{id}", competitionId).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value((String) c[3]));
        }
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void aCompetitionWithoutShowTimeSaves() throws Exception {
        CompetitionUpsertRequest request = new CompetitionUpsertRequest(unique("no_showtime"),
            futureTimestamp(1), futureTimestamp(5), null, false, adminId());

        mockMvc.perform(post("/v2/competition").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.score_showtime").doesNotExist());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void addCompetitorToCompetitionEndpointSuccess() throws Exception {
        CompetitionUpsertRequest createRequest = new CompetitionUpsertRequest(
            unique("comp_add_competitor"),
            futureTimestamp(1),
            futureTimestamp(5),
            futureTimestamp(4),
            false,
            adminId()
        );

        String createResponse = mockMvc.perform(post("/v2/competition")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(createRequest)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();

        Integer competitionId = objectMapper.readTree(createResponse).get("id").asInt();
        Integer competitorId = fixture.competitor(fixture.school(), null);

        mockMvc.perform(post("/v2/competition/{competitionId}/competitors/{competitorId}",
                competitionId, competitorId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(competitionId))
            .andExpect(jsonPath("$.competitors[*].id").isArray())
            .andExpect(jsonPath("$.competitors[*].id").value(org.hamcrest.Matchers.hasItem(competitorId)));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void removeCompetitorFromCompetitionEndpointSuccess() throws Exception {
        E2EFixture.ActiveCompetition competition = fixture.activeCompetition();
        Integer competitionId = competition.competitionId();
        Integer competitorId = competition.competitorId();

        mockMvc.perform(delete("/v2/competition/{competitionId}/competitors/{competitorId}",
                competitionId, competitorId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(competitionId));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void overwriteCompetitionCompetitorsEndpointSuccess() throws Exception {
        E2EFixture.ActiveCompetition competition = fixture.activeCompetition();
        Integer competitionId = competition.competitionId();
        List<Integer> competitorIds = List.of(fixture.competitor(competition.schoolId(), null));

        mockMvc.perform(put("/v2/competition/{competitionId}/competitors", competitionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new OverwriteCompetitionCompetitorsRequest(competitorIds))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(competitionId));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void deleteCompetitionEndpointSuccess() throws Exception {
        Timestamp startTime = futureTimestamp(1);
        Timestamp endTime = futureTimestamp(5);

        CompetitionUpsertRequest request = new CompetitionUpsertRequest(
            unique("delete_comp"),
            startTime,
            endTime,
            futureTimestamp(4),
            false,
            adminId()
        );

        String response = mockMvc.perform(post("/v2/competition")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();

        Integer competitionId = objectMapper.readTree(response).get("id").asInt();

        mockMvc.perform(delete("/v2/competition/{id}", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("Competition deleted successfully"));

        assertTrue(competitionJpaRepository.findById(competitionId).isEmpty());
    }

    @Test
    @WithMockUser(username = E2EFixture.NO_ROLES_USER)
    void listingCompetitionsIsPublic() throws Exception {
        fixture.noRolesUser();
        mockMvc.perform(get("/v2/competition"))
            .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = E2EFixture.NO_ROLES_USER)
    void creatingCompetitionWithoutPermissionIsForbidden() throws Exception {
        fixture.noRolesUser();
        mockMvc.perform(post("/v2/competition")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                // A body that passes validation: a broken one gets 400 before the permission check (spec 0002).
                .content("{\"name\":\"x\",\"organizer_id\":1}"))
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = E2EFixture.NO_ROLES_USER)
    void createCompetitionWithoutPermissionThrowsForbidden() throws Exception {
        fixture.noRolesUser();
        CompetitionUpsertRequest request = new CompetitionUpsertRequest(
            "unauthorized",
            futureTimestamp(1),
            futureTimestamp(5),
            futureTimestamp(4),
            false,
            adminId()
        );

        mockMvc.perform(post("/v2/competition")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void getCompetitionByNameNotFoundThrowsNotFound() throws Exception {
        mockMvc.perform(get("/v2/competition/by-name")
                .param("name", "nonexistent_competition_xyz"))
            .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void getCompetitionByIdNotFoundThrowsNotFound() throws Exception {
        mockMvc.perform(get("/v2/competition/{id}", E2EFixture.MISSING_ID))
            .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"admin"})
    void anUnknownStatusIsRefused() throws Exception {
        mockMvc.perform(get("/v2/competition").param("status", "soon"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("status: must be one of all, upcoming, ongoing, finished"));
        mockMvc.perform(get("/v2/competition").param("status", "Upcoming"))
            .andExpect(status().isOk());
    }
}
