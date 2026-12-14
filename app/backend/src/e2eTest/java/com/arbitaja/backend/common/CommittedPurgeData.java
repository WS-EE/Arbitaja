package com.arbitaja.backend.common;

import com.arbitaja.backend.competition.core.port.in.purge.PurgeDeletedDataUseCase;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Cleans up after a purge E2E test, the one kind of E2E test that commits its data (spec 0041,
 * {@code rules/backend-testing.md}): the purge runs each competition in a {@code REQUIRES_NEW} transaction, which
 * can't see a test transaction's rows. Make one at the start of the test, name the competitions, schools and
 * criteria the test makes, and call {@link #cleanUp()} in a {@code finally} block.
 *
 * <p>The purge under test is the cleanup: every competition still there is marked deleted long ago and purged
 * again, which removes its scoring, access and competitor rows. Then the schools and criteria the purge never
 * removes, and the audit events written since the start or about those competitions, go.
 */
public class CommittedPurgeData {

    private final JdbcTemplate jdbc;
    private final PurgeDeletedDataUseCase purge;
    private final long auditMark;
    private final List<Integer> competitions = new ArrayList<>();
    private final List<Integer> schools = new ArrayList<>();
    private final List<Integer> criteria = new ArrayList<>();

    public CommittedPurgeData(JdbcTemplate jdbc, PurgeDeletedDataUseCase purge) {
        this.jdbc = jdbc;
        this.purge = purge;
        this.auditMark = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM audit_event", Long.class);
    }

    public int competition(int id) {
        competitions.add(id);
        return id;
    }

    public int school(int id) {
        schools.add(id);
        return id;
    }

    public int criterion(int id) {
        criteria.add(id);
        return id;
    }

    public void cleanUp() {
        for (int id : competitions) {
            jdbc.update("""
                UPDATE competition SET archived_at = COALESCE(archived_at, now()),
                                       deleted_at = now() - interval '10000 days' WHERE id = ?""", id);
        }
        if (!competitions.isEmpty()) {
            purge.purge();
        }
        for (int id : criteria) {
            jdbc.update("DELETE FROM competition_scoring_criteria WHERE criteria_id = ?", id);
            jdbc.update("DELETE FROM scoring_criteria WHERE id = ?", id);
        }
        for (int id : schools) {
            jdbc.update("DELETE FROM school WHERE id = ?", id);
        }
        jdbc.update("DELETE FROM audit_event WHERE id > ?", auditMark);
        for (int id : competitions) { // events setUp wrote before the mark
            jdbc.update("DELETE FROM audit_event WHERE competition_id = ?", id);
        }
    }
}
