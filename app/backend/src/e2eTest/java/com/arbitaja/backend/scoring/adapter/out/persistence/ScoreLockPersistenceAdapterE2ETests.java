package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort.ScoreKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec 0040: score locks against PostgreSQL. The test's transaction takes a lock; a second connection,
 * outside it, asks for keys with a short lock timeout. Advisory locks need no rows, so nothing is written
 * and the test transaction rolls back as usual.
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
