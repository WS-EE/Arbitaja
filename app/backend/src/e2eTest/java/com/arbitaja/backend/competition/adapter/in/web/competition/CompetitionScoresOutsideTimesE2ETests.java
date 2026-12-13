package com.arbitaja.backend.competition.adapter.in.web.competition;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.competition.adapter.in.web.CompetitionWebE2EBase;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.request.CompetitionUpsertRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Spec 0027: counting recorded scores outside new competition times, before saving
 * ({@code GET /v2/competition/{id}/scores-outside}) and in the {@code PUT} response.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "admin")
class CompetitionScoresOutsideTimesE2ETests extends CompetitionWebE2EBase {

    @Autowired
    private JdbcTemplate jdbc;

    private int competitionId;
    private int competitorId;
    private int criterionId;
    private Instant start;
    private Instant end;

    /**
     * The fixture's competition (started an hour ago, ends tomorrow) with one score inside its times, one
     * before the start, one corrected score before the start (it counts once) and one after the end.
     */
    @BeforeEach
    void setUp() {
        competitionId = fixture.competition();
        competitorId = fixture.competitor(fixture.school(), competitionId);
        criterionId = jdbc.queryForObject("""
            INSERT INTO scoring_criteria (name, description, is_manual, total_points, expected_result, visibility_level)
            VALUES (?, 'e2e', true, 10, 'e2e', 0) RETURNING id""", Integer.class, unique("crit"));
        jdbc.update("INSERT INTO competition_scoring_criteria (competition_id, criteria_id) VALUES (?, ?)",
            competitionId, criterionId);
        start = jdbc.queryForObject("SELECT start_time FROM competition WHERE id = ?", Timestamp.class, competitionId)
            .toInstant();
        end = jdbc.queryForObject("SELECT end_time FROM competition WHERE id = ?", Timestamp.class, competitionId)
            .toInstant();

        score(start.plus(Duration.ofMinutes(30)), null);
        score(start.minus(Duration.ofHours(1)), null);
        int corrected = score(start.minus(Duration.ofHours(2)), null);
        score(start.minus(Duration.ofHours(2)), corrected);
        score(end.plus(Duration.ofHours(3)), null);
    }

    private int score(Instant at, Integer replacesId) {
        return jdbc.queryForObject("""
            INSERT INTO scoring_history (competitor_id, competition_id, scoring_criteria_id, points_given, created_at,
                                         added_by_user_id, replaces_id)
            VALUES (?, ?, ?, 4, ?, ?, ?) RETURNING id""", Integer.class, competitorId, competitionId, criterionId,
            Timestamp.from(at), fixture.adminId(), replacesId);
    }

    @Test
    void countsCurrentScoresOutsideTheAskedTimes() throws Exception {
        mockMvc.perform(get("/v2/competition/{id}/scores-outside", competitionId)
                .param("start_time", start.toString()).param("end_time", end.toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scores_before_start").value(2))
            .andExpect(jsonPath("$.first_before_start").value(notNullValue()))
            .andExpect(jsonPath("$.scores_after_end").value(1))
            .andExpect(jsonPath("$.last_after_end").value(notNullValue()));

        mockMvc.perform(get("/v2/competition/{id}/scores-outside", competitionId)
                .param("start_time", start.minus(Duration.ofHours(3)).toString())
                .param("end_time", end.plus(Duration.ofHours(4)).toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scores_before_start").value(0))
            .andExpect(jsonPath("$.first_before_start").value(nullValue()))
            .andExpect(jsonPath("$.scores_after_end").value(0))
            .andExpect(jsonPath("$.last_after_end").value(nullValue()));

        // Moving the end before the score inside counts it too.
        mockMvc.perform(get("/v2/competition/{id}/scores-outside", competitionId)
                .param("start_time", start.toString())
                .param("end_time", start.plus(Duration.ofMinutes(10)).toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scores_after_end").value(2));
    }

    @Test
    void badTimesAreRefusedWithTheFormMessages() throws Exception {
        mockMvc.perform(get("/v2/competition/{id}/scores-outside", competitionId)
                .param("start_time", end.toString()).param("end_time", start.toString()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("The end time must be after the start time"));
        mockMvc.perform(get("/v2/competition/{id}/scores-outside", competitionId)
                .param("start_time", start.toString()))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/v2/competition/{id}/scores-outside", E2EFixture.MISSING_ID)
                .param("start_time", start.toString()).param("end_time", end.toString()))
            .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = E2EFixture.NO_ROLES_USER)
    void needsManageCompetitionsInTheCompetition() throws Exception {
        fixture.noRolesUser();
        mockMvc.perform(get("/v2/competition/{id}/scores-outside", competitionId)
                .param("start_time", start.toString()).param("end_time", end.toString()))
            .andExpect(status().isForbidden());
    }

    @Test
    void theUpdateIsAcceptedAndCountsTheScoresOutside() throws Exception {
        Instant newEnd = start.plus(Duration.ofMinutes(10)).truncatedTo(ChronoUnit.SECONDS);
        CompetitionUpsertRequest request = new CompetitionUpsertRequest(unique("moved"), Timestamp.from(start),
            Timestamp.from(newEnd), null, false, adminId());

        mockMvc.perform(put("/v2/competition/{id}", competitionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(competitionId))
            .andExpect(jsonPath("$.scores_before_start").value(2))
            .andExpect(jsonPath("$.scores_after_end").value(2));

        // Only the update response carries the counts.
        mockMvc.perform(get("/v2/competition/{id}", competitionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scores_before_start").doesNotExist())
            .andExpect(jsonPath("$.scores_after_end").doesNotExist());
    }

    @Test
    void anUpdateKeepingEveryScoreInsideCountsNone() throws Exception {
        CompetitionUpsertRequest request = new CompetitionUpsertRequest(unique("widened"),
            Timestamp.from(start.minus(Duration.ofHours(3))), Timestamp.from(end.plus(Duration.ofHours(4))), null,
            false, adminId());

        mockMvc.perform(put("/v2/competition/{id}", competitionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scores_before_start").value(0))
            .andExpect(jsonPath("$.scores_after_end").value(0));
    }
}
