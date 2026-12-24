package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import jakarta.persistence.EntityManager;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;

import static com.arbitaja.backend.common.persistence.NativeValues.intArray;
import static com.arbitaja.backend.common.persistence.NativeValues.longArray;

/**
 * Score locks as PostgreSQL transaction-scoped advisory locks (spec 0040). The key packs the three ids into
 * one {@code bigint}, 21 bits each, so ids from 2,097,152 up can share a key with others: that only makes one
 * wait for the other. A batch takes its keys in ascending order and a person takes one, so they never
 * deadlock. {@code pg_advisory_xact_lock} returns {@code void}, which is read as text.
 */
@Component
@RequiredArgsConstructor
public class ScoreLockPersistenceAdapter implements ScoreLockPort {

    // PostgreSQL keeps two-integer keys separate from bigint score keys. Namespace 1 protects criterion maxima.
    private static final int CRITERION_LOCK = 1;
    private static final long ID_BITS = 21;
    private static final long ID_MASK = (1L << ID_BITS) - 1;

    private final EntityManager entityManager;

    @Override
    public void lockCriterionForUpdate(@NonNull Integer criterionId) {
        entityManager.createNativeQuery("SELECT CAST(pg_advisory_xact_lock(:namespace, :criterionId) AS text)")
            .setParameter("namespace", CRITERION_LOCK)
            .setParameter("criterionId", criterionId)
            .getSingleResult();
    }

    @Override
    public void lock(@NonNull Integer competitionId, @NonNull Integer competitorId, @NonNull Integer criterionId) {
        entityManager.createNativeQuery("""
                SELECT CAST(pg_advisory_xact_lock_shared(:namespace, :criterionId) AS text),
                       CAST(pg_advisory_xact_lock(:key) AS text)
                """)
            .setParameter("namespace", CRITERION_LOCK)
            .setParameter("criterionId", criterionId)
            .setParameter("key", key(competitionId, competitorId, criterionId))
            .getSingleResult();
    }

    @Override
    public void lockAll(@NonNull Integer competitionId, @NonNull Collection<ScoreKey> scores) {
        List<Long> keys = scores.stream()
            .map(score -> key(competitionId, score.competitorId(), score.criterionId()))
            .distinct()
            .sorted()
            .toList();
        if (keys.isEmpty()) {
            return;
        }
        // Sorted here and in SQL: PostgreSQL calls a volatile function in the select list after ORDER BY.
        entityManager.createNativeQuery("""
                SELECT CAST(pg_advisory_xact_lock_shared(:namespace, id) AS text)
                FROM unnest(CAST(:criteria AS integer[])) AS id
                UNION ALL
                (SELECT CAST(pg_advisory_xact_lock(k) AS text)
                FROM unnest(CAST(:keys AS bigint[])) AS k
                ORDER BY k)
                """)
            .setParameter("namespace", CRITERION_LOCK)
            .setParameter("criteria", intArray(scores.stream().map(ScoreKey::criterionId).distinct().sorted().toList()))
            .setParameter("keys", longArray(keys))
            .getResultList();
    }

    static long key(int competitionId, int competitorId, int criterionId) {
        return (competitionId & ID_MASK) << (2 * ID_BITS)
            | (competitorId & ID_MASK) << ID_BITS
            | (criterionId & ID_MASK);
    }
}
