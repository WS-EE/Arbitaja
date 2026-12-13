package com.arbitaja.backend.competition.adapter.in.web.competition;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.competition.adapter.in.web.CompetitionWebE2EBase;
import com.arbitaja.backend.competition.core.port.in.purge.PurgeDeletedDataUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0024 part 3: archiving, the read-only rules, deleting a competition with scores, the Deleted list,
 * restoring, and the purge.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class CompetitionLifecycleE2ETests extends CompetitionWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PurgeDeletedDataUseCase purgeDeletedData;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private int competitionId;
    private int competitorId;
    private int criterionId;
    private String name;

    @BeforeEach
    void setUp() {
        name = unique("Lifecycle");
        competitionId = fixture.competition(name);
        competitorId = fixture.competitor(fixture.school(), competitionId);
        criterionId = jdbc.queryForObject("""
            INSERT INTO scoring_criteria (name, description, is_manual, total_points, expected_result, visibility_level)
            VALUES (?, 'e2e', true, 10, 'e2e', 0) RETURNING id""", Integer.class, unique("crit"));
        jdbc.update("INSERT INTO competition_scoring_criteria (competition_id, criteria_id) VALUES (?, ?)",
            competitionId, criterionId);
        jdbc.update("""
            INSERT INTO scoring_history (competitor_id, competition_id, scoring_criteria_id, points_given, created_at,
                                         added_by_user_id)
            VALUES (?, ?, ?, 4, now() - interval '30 minutes', ?)""", competitorId, competitionId, criterionId,
            fixture.adminId());
    }

    /** Ends the competition and publishes its scores, so it can be archived. */
    private void endAndPublish() {
        jdbc.update("""
            UPDATE competition SET start_time = now() - interval '2 days', end_time = now() - interval '1 day',
                                   score_showtime = NULL, publish_scores = true WHERE id = ?""", competitionId);
        entityManager.clear();
    }

    private void archive() throws Exception {
        endAndPublish();
        mockMvc.perform(post("/v2/competition/{id}/archive", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.archived_at").value(notNullValue()))
            .andExpect(jsonPath("$.archived_by").value("admin"));
    }

    @Test
    void archivingNeedsTheEndAndPublishedScores() throws Exception {
        mockMvc.perform(post("/v2/competition/{id}/archive", competitionId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("The competition hasn't ended yet"));
        jdbc.update("UPDATE competition SET start_time = now() - interval '2 days', end_time = now() - interval '1 day',"
            + " score_showtime = NULL WHERE id = ?", competitionId);
        entityManager.clear();
        mockMvc.perform(post("/v2/competition/{id}/archive", competitionId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Publish the scores before archiving"));
    }

    @Test
    void anArchivedCompetitionIsReadOnly() throws Exception {
        archive();
        String readOnly = "Competition '" + name + "' is archived. Unarchive it before changing it.";

        mockMvc.perform(put("/v2/competition/{id}", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", name + " renamed",
                    "start_time", "2026-01-01T09:00:00Z", "end_time", "2026-01-01T18:00:00Z",
                    "publish_scores", false, "organizer_id", fixture.adminId()))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(readOnly));
        mockMvc.perform(delete("/v2/competition/{c}/competitors/{p}", competitionId, competitorId))
            .andExpect(status().isConflict());
        mockMvc.perform(delete("/v2/scoring/criteria/{c}/competitions/{comp}", criterionId, competitionId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(readOnly));
        mockMvc.perform(delete("/v2/competitor/{id}", competitorId)).andExpect(status().isConflict());
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_event WHERE action = 'COMPETITION_ARCHIVED' AND competition_id = ?",
            Integer.class, competitionId));

        mockMvc.perform(post("/v2/competition/{id}/unarchive", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.archived_at").doesNotExist());
    }

    @Test
    void anArchivedCompetitionRefusesApiKeysWithoutRevokingThem() throws Exception {
        String key = objectMapper.readTree(mockMvc.perform(post("/v2/user/me/api-keys")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", unique("key"), "competition_id", competitionId))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("secret").asText();
        archive();

        mockMvc.perform(post("/v2/scoring/history").header("X-API-KEY", key).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("competition_id", competitionId,
                    "competitor_id", competitorId, "criteria_id", criterionId, "points", 1))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("archived")));
        assertEquals(0, jdbc.queryForObject(
            "SELECT COUNT(*) FROM api_key WHERE competition_id = ? AND revoked_at IS NOT NULL", Integer.class,
            competitionId));
    }

    @Test
    void anOrganiserArchivesButDoesNotUnarchiveOrDelete() throws Exception {
        endAndPublish();
        int userId = fixture.noRolesUser();
        jdbc.update("INSERT INTO user_role (user_id, role_id, competition_id) SELECT ?, id, ? FROM role WHERE name = 'organiser'",
            userId, competitionId);
        var organiser = user(E2EFixture.NO_ROLES_USER);

        mockMvc.perform(post("/v2/competition/{id}/archive", competitionId).with(organiser)).andExpect(status().isOk());
        mockMvc.perform(post("/v2/competition/{id}/unarchive", competitionId).with(organiser))
            .andExpect(status().isForbidden());
        mockMvc.perform(delete("/v2/competition/{id}", competitionId).with(organiser)).andExpect(status().isForbidden());
    }

    @Test
    void aCompetitionWithScoresIsDeletedOnlyWhenArchivedAndCanBeRestored() throws Exception {
        mockMvc.perform(delete("/v2/competition/{id}", competitionId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Competition '" + name + "' has recorded scores. Archive it first."));

        archive();
        mockMvc.perform(delete("/v2/competition/{id}", competitionId)).andExpect(status().isOk());
        entityManager.clear();

        // Hidden everywhere, with its scores left in place.
        mockMvc.perform(get("/v2/competition/{id}", competitionId)).andExpect(status().isNotFound());
        mockMvc.perform(get("/v2/scoring/dashboard/competition/{id}/history", competitionId))
            .andExpect(status().isNotFound());
        mockMvc.perform(get("/v2/competition").param("search", name))
            .andExpect(jsonPath("$.totalElements").value(0));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_history WHERE competition_id = ?",
            Integer.class, competitionId));
        mockMvc.perform(get("/v2/competition/deleted").param("size", "200"))
            .andExpect(jsonPath("$.content[?(@.id == " + competitionId + ")].score_count").value(hasItem(1)));

        // Its name stays taken, and its competitor and criterion stay in use.
        mockMvc.perform(post("/v2/competition").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", name,
                    "start_time", "2026-01-01T09:00:00Z", "end_time", "2026-01-01T18:00:00Z",
                    "publish_scores", false, "organizer_id", fixture.adminId()))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("A deleted competition is called '" + name + "'")));
        mockMvc.perform(delete("/v2/scoring/criteria/{id}", criterionId)).andExpect(status().isConflict());

        mockMvc.perform(post("/v2/competition/{id}/restore", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.archived_at").value(notNullValue()));
        mockMvc.perform(get("/v2/competition/{id}", competitionId)).andExpect(status().isOk());
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_event WHERE action = 'COMPETITION_RESTORED' AND competition_id = ?",
            Integer.class, competitionId));
    }

    @Test
    void thePurgeRemovesOnlyWhatIsPastTheRetention() throws Exception {
        archive();
        mockMvc.perform(delete("/v2/competition/{id}", competitionId)).andExpect(status().isOk());
        int keptCompetition = fixture.competition();
        int sharedCompetitor = fixture.competitor(fixture.school(), keptCompetition);
        fixture.enrol(sharedCompetitor, competitionId);
        entityManager.flush();

        // Not yet due: nothing of it goes.
        purgeDeletedData.purge();
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM competition WHERE id = ?", Integer.class, competitionId));

        Integer personalDataId = jdbc.queryForObject("SELECT personal_data_id FROM competitor WHERE id = ?",
            Integer.class, competitorId);
        // Deleted score rows of a competition that stays: only the old ones go.
        int keptCriterion = jdbc.queryForObject("""
            INSERT INTO scoring_criteria (name, description, is_manual, total_points, expected_result, visibility_level)
            VALUES (?, 'e2e', true, 10, 'e2e', 0) RETURNING id""", Integer.class, unique("crit"));
        jdbc.update("""
            INSERT INTO scoring_history_deleted (id, competition_id, competitor_id, scoring_criteria_id, points_given,
                                                 created_at, deleted_at, deletion_batch_id)
            VALUES (-910001, ?, ?, ?, 1, now(), now() - interval '91 days', gen_random_uuid()),
                   (-910002, ?, ?, ?, 1, now(), now() - interval '89 days', gen_random_uuid())""",
            keptCompetition, sharedCompetitor, keptCriterion, keptCompetition, sharedCompetitor, keptCriterion);

        jdbc.update("UPDATE competition SET deleted_at = now() - interval '91 days' WHERE id = ?", competitionId);
        var result = purgeDeletedData.purge();

        assertEquals(true, result.competitionNames().contains(name));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM competition WHERE id = ?", Integer.class, competitionId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_history WHERE competition_id = ?",
            Integer.class, competitionId));
        // The competitor only it used goes; one another competition uses stays; so does the unused criterion go.
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM competitor WHERE id = ?", Integer.class, competitorId));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM competitor WHERE id = ?", Integer.class, sharedCompetitor));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_criteria WHERE id = ?", Integer.class, criterionId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM personal_data WHERE id = ?", Integer.class,
            personalDataId));
        assertEquals(List.of(-910002), jdbc.queryForList(
            "SELECT id FROM scoring_history_deleted WHERE id IN (-910001, -910002)", Integer.class));
        assertEquals(1, jdbc.queryForObject("""
            SELECT COUNT(*) FROM audit_event WHERE action = 'DELETED_DATA_PURGED'
              AND details ->> 'competition_names' LIKE ?""", Integer.class, "%" + name + "%"));
    }
}
