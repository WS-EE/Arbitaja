package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.common.E2EFixture;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.port.in.criterion.ManageScoringCriterionUseCase;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort.ScoreKey;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 0040: score locks against PostgreSQL. The test's transaction takes a lock; a second connection,
 * outside it, asks for keys with a short lock timeout. The competition row test writes only in the
 * test transaction and rolls back as usual.
 */
@SpringBootTest(classes = ArbitajaBackendApplication.class)
@Transactional
class ScoreLockPersistenceAdapterE2ETests {

    /** Ids no test row has, below the 21 bits a key keeps of each. */
    private static final int COMPETITION = 2_000_001;
    private static final int COMPETITOR = 2_000_002;
    private static final int CRITERION = 2_000_003;
    private static final String LOCK_NOT_AVAILABLE = "55P03";

    @Autowired
    private ScoreLockPort scoreLocks;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private ScoringCompetitionLookupPort competitions;
    @Autowired
    private ManageScoringCriterionUseCase criteria;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void aPendingCriterionLinkLocksTheCurrentCompetitionBeforeCreatingAnything() {
        int id = new E2EFixture(jdbc).competition();
        competitions.findById(id).orElseThrow();
        jdbc.update("UPDATE competition SET archived_at = now() WHERE id = ?", id);
        String name = E2EFixture.unique("stale-criterion");
        var command = ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder()
            .name(name).competitionId(id).totalPoints(10.0).manual(true).build();

        assertThrows(StateConflictException.class, () -> criteria.createScoringCriterion(command));
        assertTrue(jdbc.queryForObject("SELECT xmax = pg_current_xact_id()::xid FROM competition WHERE id = ?",
            Boolean.class, id));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM scoring_criteria WHERE name = ?", Integer.class, name));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM competition_scoring_criteria WHERE competition_id = ?",
            Integer.class, id));
    }

    @Test
    void scoringLocksTheCurrentCompetitionEvenIfAuthorizationReadItBeforePublicationOrClosure() {
        int id = new E2EFixture(jdbc).competition();
        var initial = competitions.findById(id).orElseThrow();
        assertFalse(initial.isScorePublished());

        // Change the database while the earlier entity remains in the persistence context.
        jdbc.update("UPDATE competition SET publish_scores = true WHERE id = ?", id);
        assertTrue(competitions.findForScoring(id).orElseThrow().isScorePublished());
        jdbc.update("UPDATE competition SET publish_scores = false, agent_scoring_closed_at = now() WHERE id = ?", id);
        var closed = competitions.findForScoring(id).orElseThrow();
        assertFalse(closed.isScorePublished());
        assertTrue(closed.getAgentScoringClosedAt() != null);

        // PostgreSQL puts the lock owner's transaction ID in xmax, even on a new, uncommitted row.
        assertTrue(jdbc.queryForObject("SELECT xmax = pg_current_xact_id()::xid FROM competition WHERE id = ?",
            Boolean.class, id));
    }

    @Test
    void anotherTransactionWaitsForTheSameKeyUntilTheFirstEndsAndNotForAnother() throws SQLException {
        scoreLocks.lock(COMPETITION, COMPETITOR, CRITERION);

        long same = ScoreLockPersistenceAdapter.key(COMPETITION, COMPETITOR, CRITERION);
        long other = ScoreLockPersistenceAdapter.key(COMPETITION, COMPETITOR, CRITERION + 1);
        assertFalse(lockFromAnotherConnection(same));
        assertTrue(lockFromAnotherConnection(other));

        TestTransaction.end();
        assertTrue(lockFromAnotherConnection(same));
    }

    @Test
    void aBatchHoldsEveryKeyItTook() throws SQLException {
        scoreLocks.lockAll(COMPETITION, List.of(new ScoreKey(COMPETITOR, CRITERION + 2),
            new ScoreKey(COMPETITOR, CRITERION), new ScoreKey(COMPETITOR, CRITERION)));

        assertFalse(lockFromAnotherConnection(ScoreLockPersistenceAdapter.key(COMPETITION, COMPETITOR, CRITERION)));
        assertFalse(lockFromAnotherConnection(
            ScoreLockPersistenceAdapter.key(COMPETITION, COMPETITOR, CRITERION + 2)));
        assertTrue(lockFromAnotherConnection(
            ScoreLockPersistenceAdapter.key(COMPETITION, COMPETITOR, CRITERION + 1)));
    }

    @Test
    void scoringAndEditingTheMaximumExcludeEachOtherButAllowOtherScores() throws SQLException {
        scoreLocks.lock(COMPETITION, COMPETITOR, CRITERION);
        scoreLocks.lockAll(COMPETITION, List.of(new ScoreKey(COMPETITOR, CRITERION + 1)));
        for (int id : List.of(CRITERION, CRITERION + 1)) {
            assertFalse(tryCriterionLock(id, false));
            assertTrue(tryCriterionLock(id, true));
        }
        assertTrue(tryCriterionLock(CRITERION + 2, false));
        TestTransaction.end();
        TestTransaction.start();
        scoreLocks.lockCriterionForUpdate(CRITERION);
        assertFalse(tryCriterionLock(CRITERION, true));
        assertTrue(tryCriterionLock(CRITERION + 1, true));
    }

    private boolean tryCriterionLock(int id, boolean shared) throws SQLException {
        String function = shared ? "pg_try_advisory_xact_lock_shared" : "pg_try_advisory_xact_lock";
        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement("SELECT " + function + "(1, ?)")) {
            statement.setInt(1, id);
            try (var result = statement.executeQuery()) {
                result.next();
                return result.getBoolean(1);
            }
        }
    }

    /** Asks for the key on a connection of its own, waiting at most 300 ms; true when it got it. */
    private boolean lockFromAnotherConnection(long key) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            try {
                statement.execute("SET LOCAL lock_timeout = '300ms'");
                statement.execute("SELECT pg_advisory_xact_lock(" + key + ")");
                return true;
            } catch (SQLException e) {
                assertEquals(LOCK_NOT_AVAILABLE, e.getSQLState(), e::getMessage);
                return false;
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }
}
