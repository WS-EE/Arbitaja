package com.arbitaja.backend.common;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

/**
 * Test data for the E2E tests (spec 0022). Every test makes the schools, competitions,
 * competitors and users it uses with this fixture, instead of taking "the first" row or a sample
 * row by name, so the suite passes against a database holding any other data.
 *
 * <p>The rows are written with {@link JdbcTemplate} on the test's own connection, so they join
 * the test transaction and are rolled back with it. Never commit them: no {@code @Commit}, no
 * {@code REQUIRES_NEW}. The purge tests are the one exception (spec 0041): see
 * {@link CommittedPurgeData}. The only seeded rows a test may rely on are the {@code admin} user,
 * the system roles and the permissions, because production has them too.
 */
public class E2EFixture {

    /** Username of the user {@link #noRolesUser()} creates, usable in {@code @WithMockUser}. */
    public static final String NO_ROLES_USER = "e2e-no-roles";

    /** An id no row has: ids are {@code integer} identities and never get this far. */
    public static final int MISSING_ID = Integer.MAX_VALUE;

    /** Display types of {@code competitor.public_display_name_type}. */
    public static final int FULL_NAME = 1;

    private final JdbcTemplate jdbc;

    public E2EFixture(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A new active competition with one school and one competitor enrolled in it. */
    public record ActiveCompetition(int competitionId, int schoolId, int competitorId) {
    }

    public static String unique(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    public int adminId() {
        return jdbc.queryForObject("SELECT id FROM \"user\" WHERE username = 'admin'", Integer.class);
    }

    public int school() {
        return jdbc.queryForObject(
            "INSERT INTO school (name, created_at) VALUES (?, now()) RETURNING id", Integer.class, unique("e2e school"));
    }

    /**
     * A competition that is active now: it started an hour ago, ends tomorrow and shows scores
     * in between. The admin organizes it, scores aren't published.
     */
    public int competition(String name) {
        return jdbc.queryForObject("""
            INSERT INTO competition (name, organizer_id, start_time, end_time, score_showtime, publish_scores)
            VALUES (?, ?, now() - interval '1 hour', now() + interval '1 day', now() + interval '12 hours', false)
            RETURNING id""", Integer.class, name, adminId());
    }

    public int competition() {
        return competition(unique("e2e competition"));
    }

    /** A competitor shown by full name, with a unique alias and email, enrolled in the competition when one is given. */
    public int competitor(int schoolId, Integer competitionId) {
        String alias = unique("e2e_competitor");
        Integer personalDataId = jdbc.queryForObject("""
            INSERT INTO personal_data (full_name, email, school_id, created_at)
            VALUES (?, ?, ?, now()) RETURNING id""",
            Integer.class, "E2E " + alias, alias + "@example.com", schoolId);
        Integer competitorId = jdbc.queryForObject("""
            INSERT INTO competitor (public_display_name_type, alias, personal_data_id)
            VALUES (?, ?, ?) RETURNING id""", Integer.class, FULL_NAME, alias, personalDataId);
        if (competitionId != null) {
            enrol(competitorId, competitionId);
        }
        return competitorId;
    }

    public void enrol(int competitorId, int competitionId) {
        jdbc.update("INSERT INTO competitor_competition (competitor_id, competition_id) VALUES (?, ?)",
            competitorId, competitionId);
    }

    public ActiveCompetition activeCompetition() {
        int competitionId = competition();
        int schoolId = school();
        int competitorId = competitor(schoolId, competitionId);
        return new ActiveCompetition(competitionId, schoolId, competitorId);
    }

    /**
     * The user {@link #NO_ROLES_USER}: no role assignments, so no permissions. Calling it again in
     * the same test returns the same user.
     */
    public int noRolesUser() {
        jdbc.update("""
            INSERT INTO "user" (username, salted_password, login_enabled) VALUES (?, '!', false)
            ON CONFLICT (username) DO NOTHING""", NO_ROLES_USER);
        int id = jdbc.queryForObject("SELECT id FROM \"user\" WHERE username = ?", Integer.class, NO_ROLES_USER);
        Integer roles = jdbc.queryForObject("SELECT COUNT(*) FROM user_role WHERE user_id = ?", Integer.class, id);
        if (roles == null || roles != 0) {
            throw new IllegalStateException("The database already has a user " + NO_ROLES_USER + " with roles");
        }
        return id;
    }
}
