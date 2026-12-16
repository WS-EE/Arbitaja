package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

import com.arbitaja.backend.scoring.core.port.out.purge.ScoringPurgeRepositoryPort;
import jakarta.persistence.EntityManager;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static com.arbitaja.backend.common.persistence.NativeValues.intArray;

/**
 * The purge's deletes in native SQL (spec 0024), in foreign-key order. Every foreign key is "no action",
 * checked at the end of each statement, so a correction chain goes in one statement.
 */
@Component
@RequiredArgsConstructor
public class ScoringPurgePersistenceAdapter implements ScoringPurgeRepositoryPort {

    /** Children first: each statement only removes rows nothing left still refers to. */
    private static final List<String> COMPETITION_DELETES = List.of(
        "DELETE FROM scoring_check_run WHERE check_id IN (SELECT id FROM scoring_check WHERE competition_id = :id)",
        "DELETE FROM scoring_hold WHERE competition_id = :id",
        "DELETE FROM scoring_history_deleted WHERE competition_id = :id",
        """
        DELETE FROM scoring_history_change_batch_row
        WHERE batch_id IN (SELECT id FROM scoring_history_change_batch WHERE competition_id = :id)
        """,
        "DELETE FROM scoring_history_change_batch WHERE competition_id = :id",
        "DELETE FROM scoring_check WHERE competition_id = :id",
        // the memberships go later, with the competition; first they stop pointing at its agents
        "UPDATE competitor_competition SET agent_id = NULL WHERE competition_id = :id",
        // the built-in agent's settings (spec 0042); its files go with the next reconcile
        "DELETE FROM builtin_agent_login WHERE competition_id = :id",
        "DELETE FROM builtin_agent_competition WHERE competition_id = :id",
        "DELETE FROM builtin_agent_host_key WHERE competition_id = :id",
        "DELETE FROM builtin_agent_forgotten_key WHERE competition_id = :id",
        "DELETE FROM scoring_agent WHERE competition_id = :id",
        "DELETE FROM script WHERE competition_id = :id",
        "DELETE FROM scoring_host WHERE competition_id = :id",
        "DELETE FROM competition_scoring_criteria WHERE competition_id = :id");

    private final EntityManager entityManager;

    @Override
    public List<Integer> findLinkedCriterionIds(@NonNull Integer competitionId) {
        return ids("SELECT criteria_id FROM competition_scoring_criteria WHERE competition_id = :id",
            Map.of("id", competitionId));
    }

    @Override
    public List<Integer> findAgentUserIds(@NonNull Integer competitionId) {
        return ids("SELECT user_id FROM scoring_agent WHERE competition_id = :id AND user_id IS NOT NULL",
            Map.of("id", competitionId));
    }

    @Override
    public long deleteCompetitionData(@NonNull Integer competitionId) {
        long scores = entityManager.createNativeQuery("DELETE FROM scoring_history WHERE competition_id = :id")
            .setParameter("id", competitionId)
            .executeUpdate();
        for (String delete : COMPETITION_DELETES) {
            entityManager.createNativeQuery(delete).setParameter("id", competitionId).executeUpdate();
        }
        return scores;
    }

    @Override
    public long deleteUnusedCriteria(@NonNull Collection<Integer> criterionIds) {
        List<Integer> doomed = ids("""
            SELECT c.id FROM scoring_criteria c
            WHERE c.id = ANY(CAST(:ids AS integer[]))
              AND NOT EXISTS (SELECT 1 FROM competition_scoring_criteria l WHERE l.criteria_id = c.id)
              AND NOT EXISTS (SELECT 1 FROM scoring_history sh WHERE sh.scoring_criteria_id = c.id)
              AND NOT EXISTS (SELECT 1 FROM scoring_history_deleted d WHERE d.scoring_criteria_id = c.id)
              AND NOT EXISTS (SELECT 1 FROM scoring_check k WHERE k.criterion_id = c.id)
              AND NOT EXISTS (SELECT 1 FROM scoring_hold h WHERE h.criterion_id = c.id)
            """, Map.of("ids", intArray(criterionIds)));
        if (doomed.isEmpty()) {
            return 0;
        }
        String doomedIds = intArray(doomed);
        entityManager.createNativeQuery("""
                DELETE FROM criteria_dependency
                WHERE criteria_id = ANY(CAST(:ids AS integer[])) OR dependent_on_criteria_id = ANY(CAST(:ids AS integer[]))
                """)
            .setParameter("ids", doomedIds)
            .executeUpdate();
        return entityManager.createNativeQuery("DELETE FROM scoring_criteria WHERE id = ANY(CAST(:ids AS integer[]))")
            .setParameter("ids", doomedIds)
            .executeUpdate();
    }

    @Override
    public long deleteDeletedScoresBefore(@NonNull Instant cutoff) {
        Timestamp before = Timestamp.from(cutoff);
        entityManager.createNativeQuery("""
                DELETE FROM scoring_history_change_batch_row
                WHERE row_id IN (SELECT id FROM scoring_history_deleted WHERE deleted_at < :cutoff)
                """)
            .setParameter("cutoff", before)
            .executeUpdate();
        return entityManager.createNativeQuery("DELETE FROM scoring_history_deleted WHERE deleted_at < :cutoff")
            .setParameter("cutoff", before)
            .executeUpdate();
    }

    private List<Integer> ids(String sql, Map<String, Object> parameters) {
        var query = entityManager.createNativeQuery(sql);
        parameters.forEach(query::setParameter);
        return query.getResultList().stream().map(NativeValues::integer).toList();
    }
}
