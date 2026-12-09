package com.arbitaja.backend.pam.adapter.in.web.access;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.request.CreateRoleRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.RoleAssignmentRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0020: a competitor who is also a user shares the user's personal data, found by email, so
 * the conflict-of-interest rule follows the person. Linking is checked and audited.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class CompetitorUserLinkE2ETests extends PamWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void aUsersEmailWithoutLinkingIs409() throws Exception {
        CreatedUser judge = createUserThroughApi("coi_judge");

        createCompetitor(judge.request().getEmail().toUpperCase(), null, null)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(
                "This email belongs to user '" + judge.username() + "'. Link the competitor to that user, or use another email."));
    }

    @Test
    void linkingSwitchesOnTheConflictOfInterestAndIsAudited() throws Exception {
        int competition = createCompetition("Linked");
        CreatedUser judge = createUserThroughApi("coi_linked");
        mockMvc.perform(put("/v2/user/{id}/roles", judge.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("roleIds", List.of(roleId("admin"))))))
            .andExpect(status().isOk());

        createCompetitor(judge.request().getEmail(), true, competition)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.personal_data.full_name").value(judge.request().getFullName()));

        mockMvc.perform(get("/v2/user/{id}/permissions", judge.id()).param("competition_id", String.valueOf(competition)))
            .andExpect(jsonPath("$[*].key").value(not(hasItem("RECORD_SCORING_RESULTS"))))
            .andExpect(jsonPath("$[*].key").value(not(hasItem("VIEW_UNPUBLISHED_RESULTS"))));
        assertEquals(1, jdbc.queryForObject(
            "SELECT count(*) FROM audit_event WHERE action = 'COMPETITOR_LINKED_TO_USER' AND target_user_id = ?",
            Integer.class, judge.id()));
    }

    @Test
    void linkingNeedsAssignRoles() throws Exception {
        CreatedUser target = createUserThroughApi("coi_target");
        CreatedUser clerk = createUserThroughApi("coi_clerk");
        int role = createRoleWith("competitor_clerk", "MANAGE_COMPETITORS");
        mockMvc.perform(post("/v2/user/{id}/roles", clerk.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new RoleAssignmentRequest(role, null))))
            .andExpect(status().isOk());

        mockMvc.perform(post("/v2/competitor").with(user(clerk.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(competitorBody(target.request().getEmail(), true, null))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value(containsString("ASSIGN_ROLES")));
    }

    @Test
    void aCompetitorsNameCanBeCorrectedAfterScoresWereRecorded() throws Exception {
        int competition = createCompetition("Typo");
        String body = createCompetitor(unique("typo") + "@example.com", null, competition)
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int competitorId = objectMapper.readTree(body).get("id").asInt();
        int personalDataId = objectMapper.readTree(body).get("personal_data").get("id").asInt();
        jdbc.update("INSERT INTO scoring_history (competition_id, competitor_id, points_given, created_at) VALUES (?, ?, 1, now())",
            competition, competitorId);

        Map<String, Object> edit = competitorBody("", null, null);
        edit.put("personal_data_id", personalDataId);
        edit.put("full_name", "Corrected Name");
        mockMvc.perform(put("/v2/competitor/{id}", competitorId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(edit)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.personal_data.full_name").value("Corrected Name"));
    }

    private ResultActions createCompetitor(String email, Boolean linkToUser, Integer competitionId) throws Exception {
        return mockMvc.perform(post("/v2/competitor")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(competitorBody(email, linkToUser, competitionId))));
    }

    private Map<String, Object> competitorBody(String email, Boolean linkToUser, Integer competitionId) {
        Map<String, Object> body = new HashMap<>();
        body.put("alias", unique("alias"));
        body.put("public_display_name_type", 1);
        body.put("full_name", "Typed Name");
        body.put("email", email);
        body.put("school_id", fixture.school());
        body.put("competition_id", competitionId);
        body.put("link_to_user", linkToUser);
        return body;
    }

    private int createRoleWith(String name, String key) throws Exception {
        String role = mockMvc.perform(post("/v2/roles/create")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                    new CreateRoleRequest(unique(name), "only " + key, List.of(permissionIdByKey(key))))))
            .andExpect(status().is2xxSuccessful())
            .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(role).get("id").asInt();
    }

    private int roleId(String name) {
        return roleJpaRepository.findByName(name).orElseThrow().getId();
    }

    private int createCompetition(String name) {
        return jdbc.queryForObject("""
            INSERT INTO competition (name, start_time, end_time, publish_scores)
            VALUES (?, now() - interval '1 day', now() + interval '1 day', false) RETURNING id""",
            Integer.class, unique(name));
    }
}
