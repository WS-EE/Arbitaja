package com.arbitaja.backend.pam.adapter.in.web.access;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import com.arbitaja.backend.pam.adapter.in.web.role.dto.request.CreateRoleRequest;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.RoleAssignmentRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0034 (decisions/0035.*): a competitor links to a user explicitly and keeps its own data in published
 * competitions; the conflict-of-interest rule follows the link and an email match.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class CompetitorUserLinkE2ETests extends PamWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void aUsersEmailNeedsNoLinkAndThePossibleUserIsOffered() throws Exception {
        CreatedUser judge = createUserThroughApi("hint_judge");

        createCompetitor(judge.request().getEmail().toUpperCase(), null)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.user").doesNotExist());
        mockMvc.perform(get("/v2/competitor/possible-users").param("email", " " + judge.request().getEmail() + " "))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].username").value(hasItem(judge.username())));
        mockMvc.perform(get("/v2/competitor/possible-users").param("full_name", judge.request().getFullName()))
            .andExpect(jsonPath("$[*].username").value(hasItem(judge.username())));
    }

    @Test
    void linkingKeepsTheCompetitorsDataInPublishedCompetitionsOnly() throws Exception {
        CreatedUser judge = createUserThroughApi("keep_judge");
        int published = createCompetition("Published", true);
        int running = createCompetition("Running", false);
        int competitorId = idOf(createCompetitor(unique("mari") + "@kool.ee", published).andExpect(status().isCreated()));
        enrol(competitorId, running);

        mockMvc.perform(get("/v2/competitor/{id}/user-link-preview", competitorId).param("user_id", String.valueOf(judge.id())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.differing_fields").value(org.hamcrest.Matchers.hasItems("full_name", "email")))
            .andExpect(jsonPath("$.kept_in_competitions").value(org.hamcrest.Matchers.contains(competitionName(published))));
        assertEquals("Typed Name", shownIn(running, competitorId), "the preview changes nothing");

        link(competitorId, judge.id())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.user.username").value(judge.username()))
            .andExpect(jsonPath("$.personal_data.full_name").value(judge.request().getFullName()));
        assertEquals("Typed Name", shownIn(published, competitorId));
        assertSavedName(published, competitorId);
        assertEquals(judge.request().getFullName(), shownIn(running, competitorId));
        int later = createCompetition("Later", true);
        enrol(competitorId, later);
        assertEquals(judge.request().getFullName(), shownIn(later, competitorId));
        mockMvc.perform(get("/v2/competition/{id}", published))
            .andExpect(jsonPath("$.competitors[0].display_name").value("Typed Name"));

        // Turning Publish Scores off keeps the kept data; the user's profile changes the others only.
        jdbc.update("UPDATE competition SET publish_scores = false WHERE id = ?", published);
        mockMvc.perform(put("/v2/user/{id}", judge.id()).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("username", judge.username(),
                    "full_name", "Renamed Judge", "email", judge.request().getEmail()))))
            .andExpect(status().isOk());
        assertEquals("Typed Name", shownIn(published, competitorId));
        assertSavedName(published, competitorId);
        assertEquals("Renamed Judge", shownIn(running, competitorId));

        // A linked competitor's name is the user's; its alias isn't.
        Map<String, Object> edit = competitorBody("", null);
        edit.put("full_name", "Other Name");
        mockMvc.perform(put("/v2/competitor/{id}", competitorId).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(edit)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Competitor '" + jdbc.queryForObject(
                "SELECT alias FROM competitor WHERE id = ?", String.class, competitorId) + "' is linked to user '"
                + judge.username() + "'. Change the user's profile instead."));
        edit.remove("full_name");
        edit.remove("school_id");
        mockMvc.perform(put("/v2/competitor/{id}", competitorId).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(edit)))
            .andExpect(status().isOk());

        mockMvc.perform(delete("/v2/competitor/{id}/user", competitorId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.user").doesNotExist());
        assertEquals("Typed Name", shownIn(published, competitorId));
        assertSavedName(published, competitorId);
        assertEquals("Typed Name", shownIn(running, competitorId));
        assertEquals(2, jdbc.queryForObject("""
            SELECT count(*) FROM audit_event WHERE target_user_id = ?
              AND action IN ('COMPETITOR_LINKED_TO_USER', 'COMPETITOR_UNLINKED_FROM_USER')""", Integer.class, judge.id()));
    }

    @Test
    void linkingTheSamePersonKeepsNothing() throws Exception {
        CreatedUser judge = createUserThroughApi("same_judge");
        int published = createCompetition("Same", true);
        Map<String, Object> body = competitorBody(null, published);
        body.put("user_id", judge.id());
        int competitorId = idOf(mockMvc.perform(post("/v2/competitor").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.personal_data.full_name").value(judge.request().getFullName())));

        assertEquals(0, jdbc.queryForObject(
            "SELECT count(*) FROM competitor_competition WHERE competitor_id = ? AND kept_at IS NOT NULL",
            Integer.class, competitorId));
        assertEquals(judge.request().getFullName(), shownIn(published, competitorId));
    }

    @Test
    void deletingALinkedUserKeepsWhatEveryCompetitionShows() throws Exception {
        CreatedUser judge = createUserThroughApi("gone_judge");
        int published = createCompetition("Gone", true);
        int running = createCompetition("GoneRunning", false);
        int competitorId = idOf(createCompetitor(unique("gone") + "@kool.ee", published));
        enrol(competitorId, running);
        link(competitorId, judge.id()).andExpect(status().isOk());

        mockMvc.perform(delete("/v2/user/{id}", judge.id())).andExpect(status().isOk());

        assertEquals("Typed Name", shownIn(published, competitorId));
        assertSavedName(published, competitorId);
        assertEquals(judge.request().getFullName(), shownIn(running, competitorId));
        mockMvc.perform(get("/v2/competitor/{id}", competitorId)).andExpect(jsonPath("$.user").doesNotExist());
    }

    @Test
    void theConflictOfInterestFollowsTheLinkAndAnEmailMatch() throws Exception {
        int competition = createCompetition("Coi");
        CreatedUser linked = createUserThroughApi("coi_linked");
        CreatedUser sameEmail = createUserThroughApi("coi_email");
        int linkedCompetitor = idOf(createCompetitor(unique("other") + "@example.com", competition));
        link(linkedCompetitor, linked.id()).andExpect(status().isOk());
        createCompetitor(" " + sameEmail.request().getEmail().toUpperCase(), competition).andExpect(status().isCreated());

        for (CreatedUser competing : List.of(linked, sameEmail)) {
            mockMvc.perform(post("/v2/user/{id}/roles", competing.id())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new RoleAssignmentRequest(roleId("judge"), competition))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("competes in")));
        }
        mockMvc.perform(put("/v2/user/{id}/roles", linked.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("roleIds", List.of(roleId("admin"))))))
            .andExpect(status().isOk());
        mockMvc.perform(get("/v2/user/{id}/permissions", linked.id()).param("competition_id", String.valueOf(competition)))
            .andExpect(jsonPath("$[*].key").value(not(hasItem("RECORD_SCORING_RESULTS"))));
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
        int competitorId = idOf(createCompetitor(unique("clerked") + "@example.com", null));

        mockMvc.perform(put("/v2/competitor/{id}/user", competitorId).with(user(clerk.username()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("user_id", target.id()))))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value(containsString("ASSIGN_ROLES")));
    }

    @Test
    void aCompetitorsNameCanBeCorrectedAfterScoresWereRecorded() throws Exception {
        int competition = createCompetition("Typo");
        int competitorId = idOf(createCompetitor(unique("typo") + "@example.com", competition).andExpect(status().isCreated()));
        jdbc.update("INSERT INTO scoring_history (competition_id, competitor_id, points_given, created_at) VALUES (?, ?, 1, now())",
            competition, competitorId);

        Map<String, Object> edit = competitorBody("", null);
        edit.put("full_name", "Corrected Name");
        mockMvc.perform(put("/v2/competitor/{id}", competitorId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(edit)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.personal_data.full_name").value("Corrected Name"));
        assertEquals("Corrected Name", shownIn(competition, competitorId));
    }

    private ResultActions createCompetitor(String email, Integer competitionId) throws Exception {
        return mockMvc.perform(post("/v2/competitor")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(competitorBody(email, competitionId))));
    }

    private Map<String, Object> competitorBody(String email, Integer competitionId) {
        Map<String, Object> body = new HashMap<>();
        body.put("alias", unique("alias"));
        body.put("public_display_name_type", 1);
        body.put("full_name", "Typed Name");
        body.put("email", email);
        body.put("school_id", fixture.school());
        body.put("competition_id", competitionId);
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
        return createCompetition(name, false);
    }

    private void assertSavedName(int competitionId, int competitorId) throws Exception {
        String path = "/v2/scoring/dashboard/competition/{id}/criteria";
        mockMvc.perform(get(path, competitionId))
            .andExpect(status().isOk()).andExpect(jsonPath("$.competitors[0].name").value("Typed Name"));
        mockMvc.perform(get(path + "/competitor/{competitor}", competitionId, competitorId))
            .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Typed Name"));
    }

    private int createCompetition(String name, boolean published) {
        return jdbc.queryForObject("""
            INSERT INTO competition (name, start_time, end_time, publish_scores)
            VALUES (?, now() - interval '1 day', now() + interval '1 day', ?) RETURNING id""",
            Integer.class, unique(name), published);
    }

    private String competitionName(int competitionId) {
        return jdbc.queryForObject("SELECT name FROM competition WHERE id = ?", String.class, competitionId);
    }

    /** What the competition shows for the competitor: the same view feeds results, history and checks. */
    private String shownIn(int competitionId, int competitorId) {
        return jdbc.queryForObject("""
            SELECT display_name FROM competition_competitor_person WHERE competition_id = ? AND competitor_id = ?""",
            String.class, competitionId, competitorId);
    }

    private void enrol(int competitorId, int competitionId) {
        jdbc.update("INSERT INTO competitor_competition (competitor_id, competition_id) VALUES (?, ?)",
            competitorId, competitionId);
    }

    private int idOf(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asInt();
    }

    private ResultActions link(int competitorId, int userId) throws Exception {
        return mockMvc.perform(put("/v2/competitor/{id}/user", competitorId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(Map.of("user_id", userId))));
    }
}
