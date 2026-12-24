package com.arbitaja.backend.competition.adapter.in.web.competition;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.CommittedPurgeData;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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

    // Leave the earlier entity managed while changing the row through JDBC. This reproduces the
    // state a waiting writer sees after a competing transaction commits, without committing fixtures.
    @Test
    void anEditRechecksTheArchiveUnderLockEvenIfItAlreadyReadTheCompetition() throws Exception {
        endAndPublish();
        competitionJpaRepository.findById(competitionId).orElseThrow();
        jdbc.update("UPDATE competition SET archived_at = now() WHERE id = ?", competitionId);

        mockMvc.perform(put("/v2/competition/{id}", competitionId).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", name + " renamed",
                    "start_time", "2026-01-01T09:00:00Z", "end_time", "2026-01-01T18:00:00Z",
                    "publish_scores", false, "organizer_id", fixture.adminId()))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("archived")));

        assertEquals(name, jdbc.queryForObject("SELECT name FROM competition WHERE id = ? AND archived_at IS NOT NULL",
            String.class, competitionId));
        assertCompetitionLocked();
    }

    @Test
    void unarchiveCannotReviveACompetitionDeletedSinceTheEarlierRead() throws Exception {
        archive();
        jdbc.update("UPDATE competition SET deleted_at = now() WHERE id = ?", competitionId);

        mockMvc.perform(post("/v2/competition/{id}/unarchive", competitionId)).andExpect(status().isNotFound());

        assertTrue(jdbc.queryForObject("""
            SELECT archived_at IS NOT NULL AND deleted_at IS NOT NULL FROM competition WHERE id = ?""",
            Boolean.class, competitionId));
        assertEquals(0, jdbc.queryForObject("""
            SELECT COUNT(*) FROM audit_event WHERE competition_id = ? AND action = 'COMPETITION_UNARCHIVED'""",
            Integer.class, competitionId));
        assertCompetitionLocked();
    }

    @Test
    void deleteRechecksTheNameAfterAcquiringTheLock() throws Exception {
        archive();
        jdbc.update("UPDATE competition SET name = ? WHERE id = ?", name + " changed", competitionId);

        mockMvc.perform(delete("/v2/competition/{id}", competitionId).param("competition_name", name))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("current competition name")));

        assertTrue(jdbc.queryForObject("SELECT deleted_at IS NULL FROM competition WHERE id = ?",
            Boolean.class, competitionId));
        assertCompetitionLocked();
    }

    private void assertCompetitionLocked() {
        // PostgreSQL records the row lock in xmax even when the transaction only rejected the write.
        assertTrue(jdbc.queryForObject("SELECT xmax = pg_current_xact_id()::xid FROM competition WHERE id = ?",
            Boolean.class, competitionId));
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

    private String createScopedKey(int id) throws Exception {
        return objectMapper.readTree(mockMvc.perform(post("/v2/user/me/api-keys")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", unique("key"), "competition_id", id))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("secret").asText();
    }

    private void assertKeyBlockedByArchive(String key) throws Exception {
        mockMvc.perform(post("/v2/scoring/history").header("X-API-KEY", key).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("competition_id", competitionId,
                    "competitor_id", competitorId, "criteria_id", criterionId, "points", 1))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("archived")));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM api_key WHERE competition_id = ? AND revoked_at IS NULL", Integer.class,
            competitionId));
    }

    @Test
    void anArchivedCompetitionRefusesApiKeysWithoutRevokingThem() throws Exception {
        String key = createScopedKey(competitionId);
        archive();
        assertKeyBlockedByArchive(key);
    }

    @Test
    void anActiveScopedKeyBlocksDeletionOfACompetitionWithoutScores() throws Exception {
        int unscored = fixture.competition();
        createScopedKey(unscored);
        mockMvc.perform(delete("/v2/competition/{id}", unscored))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(containsString("active API keys")));
    }

    private void assignOrganiser() {
        int userId = fixture.noRolesUser();
        jdbc.update("INSERT INTO user_role (user_id, role_id, competition_id) SELECT ?, id, ? FROM role WHERE name = 'organiser'",
            userId, competitionId);
    }

    @Test
    void restoringAScoredCompetitionPreservesItsOrganiserAndScopedKey() throws Exception {
        assignOrganiser();
        String key = createScopedKey(competitionId);
        archive();
        mockMvc.perform(delete("/v2/competition/{id}", competitionId).param("competition_name", name))
            .andExpect(status().isOk());
        entityManager.clear();
        mockMvc.perform(get("/v2/competition/{id}", competitionId)).andExpect(status().isNotFound());

        mockMvc.perform(post("/v2/competition/{id}/restore", competitionId)).andExpect(status().isOk());
        assertKeyBlockedByArchive(key);
        mockMvc.perform(get("/v2/scoring/history/competition/{id}", competitionId)
                .with(user(E2EFixture.NO_ROLES_USER)))
            .andExpect(status().isOk());
    }

    @Test
    void anOrganiserArchivesButDoesNotUnarchiveOrDelete() throws Exception {
        endAndPublish();
        assignOrganiser();
        var organiser = user(E2EFixture.NO_ROLES_USER);

        mockMvc.perform(post("/v2/competition/{id}/archive", competitionId).with(organiser)).andExpect(status().isOk());
        mockMvc.perform(post("/v2/competition/{id}/unarchive", competitionId).with(organiser))
            .andExpect(status().isForbidden());
        mockMvc.perform(delete("/v2/competition/{id}", competitionId).with(organiser)).andExpect(status().isForbidden());
    }

    @Test
    void deletionRequiresTheCurrentNameOfTheArchivedCompetition() throws Exception {
        archive();
        mockMvc.perform(delete("/v2/competition/{id}", competitionId)).andExpect(status().isConflict());
        mockMvc.perform(delete("/v2/competition/{id}", competitionId).param("competition_name", name + "x"))
            .andExpect(status().isConflict());
        mockMvc.perform(get("/v2/competition/{id}", competitionId)).andExpect(status().isOk());
    }

    @Test
    void creatingACriterionCannotChangeAnArchivedCompetition() throws Exception {
        archive();
        String criterion = unique("new criterion");
        mockMvc.perform(post("/v2/scoring/criteria").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("competition_id", competitionId, "name", criterion,
                    "total_points", 10, "is_manual", true))))
            .andExpect(status().isConflict());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM scoring_criteria WHERE name = ?", Integer.class, criterion));
    }

    @Test
    void aCompetitionWithScoresIsDeletedOnlyWhenArchivedAndCanBeRestored() throws Exception {
        mockMvc.perform(delete("/v2/competition/{id}", competitionId))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Competition '" + name + "' has recorded scores. Archive it first."));

        archive();
        mockMvc.perform(delete("/v2/competition/{id}", competitionId).param("competition_name", name))
            .andExpect(status().isOk());
        entityManager.clear();

        mockMvc.perform(get("/v2/competitor/competition/{id}", competitionId)).andExpect(status().isNotFound());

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
        mockMvc.perform(get("/v2/competitor/competition/{id}", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(competitorId));
        assertEquals(1, jdbc.queryForObject(
            "SELECT COUNT(*) FROM audit_event WHERE action = 'COMPETITION_RESTORED' AND competition_id = ?",
            Integer.class, competitionId));
    }

    /**
     * Spec 0041: the purge runs each competition in its own {@code REQUIRES_NEW} transaction, which can't see this
     * test's uncommitted rows, so the purge tests commit theirs (setUp's included) and clean up in {@code finally}.
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void thePurgeRemovesOnlyWhatIsPastTheRetention() throws Exception {
        CommittedPurgeData data = committedSetUpData();
        try {
            archive();
            mockMvc.perform(delete("/v2/competition/{id}", competitionId).param("competition_name", name))
            .andExpect(status().isOk());
            int keptCompetition = data.competition(fixture.competition());
            int sharedCompetitor = fixture.competitor(data.school(fixture.school()), keptCompetition);
            fixture.enrol(sharedCompetitor, competitionId);

            // Not yet due: nothing of it goes.
            purgeDeletedData.purge();
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM competition WHERE id = ?", Integer.class,
                competitionId));

            Integer personalDataId = jdbc.queryForObject("SELECT personal_data_id FROM competitor WHERE id = ?",
                Integer.class, competitorId);
            // Deleted score rows of a competition that stays: only the old ones go. The data is committed, so the
            // ids are the test's own: negative, from its competition's id.
            int oldRow = -2 * keptCompetition;
            int newRow = oldRow - 1;
            int keptCriterion = data.criterion(jdbc.queryForObject("""
                INSERT INTO scoring_criteria (name, description, is_manual, total_points, expected_result, visibility_level)
                VALUES (?, 'e2e', true, 10, 'e2e', 0) RETURNING id""", Integer.class, unique("crit")));
            jdbc.update("""
                INSERT INTO scoring_history_deleted (id, competition_id, competitor_id, scoring_criteria_id, points_given,
                                                     created_at, deleted_at, deletion_batch_id)
                VALUES (?, ?, ?, ?, 1, now(), now() - interval '91 days', gen_random_uuid()),
                       (?, ?, ?, ?, 1, now(), now() - interval '89 days', gen_random_uuid())""",
                oldRow, keptCompetition, sharedCompetitor, keptCriterion,
                newRow, keptCompetition, sharedCompetitor, keptCriterion);

            jdbc.update("UPDATE competition SET deleted_at = now() - interval '91 days' WHERE id = ?", competitionId);
            var result = purgeDeletedData.purge();

            assertEquals(true, result.competitionNames().contains(name));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM competition WHERE id = ?", Integer.class,
                competitionId));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_history WHERE competition_id = ?",
                Integer.class, competitionId));
            // The competitor only it used goes; one another competition uses stays; so does the unused criterion go.
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM competitor WHERE id = ?", Integer.class,
                competitorId));
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM competitor WHERE id = ?", Integer.class,
                sharedCompetitor));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_criteria WHERE id = ?", Integer.class,
                criterionId));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM personal_data WHERE id = ?", Integer.class,
                personalDataId));
            assertEquals(List.of(newRow), jdbc.queryForList(
                "SELECT id FROM scoring_history_deleted WHERE id IN (?, ?)", Integer.class, oldRow, newRow));
            assertEquals(1, purgeEventsNaming(name));
        } finally {
            data.cleanUp();
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void aCompetitionThatCantBePurgedStaysRestorableAndTheOthersGo() throws Exception {
        CommittedPurgeData data = committedSetUpData();
        // A row the purge doesn't know: a table a newer feature might add, pointing at the competition.
        String blocker = "e2e_purge_blocker_" + competitionId;
        try {
            archive();
            mockMvc.perform(delete("/v2/competition/{id}", competitionId).param("competition_name", name))
            .andExpect(status().isOk());
            String otherName = unique("Purged");
            int other = data.competition(fixture.competition(otherName));
            jdbc.update("UPDATE competition SET deleted_at = now() - interval '91 days' WHERE id = ?", competitionId);
            jdbc.update("UPDATE competition SET archived_at = now(), deleted_at = now() - interval '91 days' WHERE id = ?",
                other);
            jdbc.execute("CREATE TABLE " + blocker + " (competition_id integer REFERENCES competition (id))");
            jdbc.update("INSERT INTO " + blocker + " VALUES (?)", competitionId);

            var result = purgeDeletedData.purge();

            assertEquals(true, result.failedCompetitionIds().contains(competitionId));
            assertEquals(true, result.competitionNames().contains(otherName));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM competition WHERE id = ?", Integer.class, other));
            assertEquals(1, purgeEventsNaming(otherName));
            assertEquals(0, purgeEventsNaming(name));
            // The failed one rolled back whole: its scores are there, it is listed and it can be restored.
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_history WHERE competition_id = ?",
                Integer.class, competitionId));
            mockMvc.perform(get("/v2/competition/deleted").param("size", "200"))
                .andExpect(jsonPath("$.content[?(@.id == " + competitionId + ")].score_count").value(hasItem(1)));
            mockMvc.perform(post("/v2/competition/{id}/restore", competitionId)).andExpect(status().isOk());
        } finally {
            jdbc.execute("DROP TABLE IF EXISTS " + blocker);
            data.cleanUp();
        }
    }

    /** What setUp committed, for {@link CommittedPurgeData#cleanUp()}. */
    private CommittedPurgeData committedSetUpData() {
        CommittedPurgeData data = new CommittedPurgeData(jdbc, purgeDeletedData);
        data.competition(competitionId);
        data.criterion(criterionId);
        data.school(jdbc.queryForObject("""
            SELECT pd.school_id FROM competitor c JOIN personal_data pd ON pd.id = c.personal_data_id WHERE c.id = ?""",
            Integer.class, competitorId));
        return data;
    }

    private int purgeEventsNaming(String competitionName) {
        return jdbc.queryForObject("""
            SELECT COUNT(*) FROM audit_event WHERE action = 'DELETED_DATA_PURGED'
              AND details -> 'competition_names' @> to_jsonb(ARRAY[?::text])""", Integer.class, competitionName);
    }
}
