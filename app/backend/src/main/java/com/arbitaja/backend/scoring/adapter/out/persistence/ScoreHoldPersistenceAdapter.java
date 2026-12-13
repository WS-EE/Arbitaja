package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.scoring.core.domain.model.ScoreHold;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreHoldRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoringCheckLookupPort;
import jakarta.persistence.EntityManager;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static com.arbitaja.backend.scoring.adapter.out.persistence.NativeValues.instant;
import static com.arbitaja.backend.scoring.adapter.out.persistence.NativeValues.integer;
import static com.arbitaja.backend.scoring.adapter.out.persistence.NativeValues.text;

/**
 * Holds and the check lookup (spec 0023), in native SQL. The partial unique index
 * {@code scoring_hold_one_open} keeps one open hold per competitor and criterion, so opening one
 * is an insert that does nothing on conflict.
 */
@Component
@RequiredArgsConstructor
public class ScoreHoldPersistenceAdapter implements ScoreHoldRepositoryPort, ScoringCheckLookupPort {

    private static final String SELECT_HOLD = """
        SELECT h.id, h.competition_id, h.competitor_id, h.criterion_id, h.held_by_user_id, u.username,
               h.held_at, h.released_by_user_id, h.released_at
        FROM scoring_hold h LEFT JOIN "user" u ON u.id = h.held_by_user_id
        """;

    private final EntityManager entityManager;

    @Override
    public boolean existsForCriterion(@NonNull Integer competitionId, @NonNull Integer criterionId) {
        return !entityManager.createNativeQuery(
                "SELECT 1 FROM scoring_check WHERE competition_id = :competitionId AND criterion_id = :criterionId")
            .setParameter("competitionId", competitionId)
            .setParameter("criterionId", criterionId)
            .setMaxResults(1)
            .getResultList().isEmpty();
    }

    @Override
    public Optional<ScoreHold> findOpen(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                        @NonNull Integer criterionId) {
        List<?> rows = entityManager.createNativeQuery(SELECT_HOLD + """
                WHERE h.competition_id = :competitionId AND h.competitor_id = :competitorId
                  AND h.criterion_id = :criterionId AND h.released_at IS NULL
                """)
            .setParameter("competitionId", competitionId)
            .setParameter("competitorId", competitorId)
            .setParameter("criterionId", criterionId)
            .getResultList();
        return rows.stream().findFirst().map(row -> toHold((Object[]) row));
    }

    @Override
    public List<ScoreHold> findOpenInCompetition(@NonNull Integer competitionId) {
        List<?> rows = entityManager.createNativeQuery(SELECT_HOLD
                + " WHERE h.competition_id = :competitionId AND h.released_at IS NULL ORDER BY h.id")
            .setParameter("competitionId", competitionId)
            .getResultList();
        return rows.stream().map(row -> toHold((Object[]) row)).toList();
    }

    @Override
    public ScoreHold holdIfNotHeld(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                   @NonNull Integer criterionId, Integer userId, @NonNull Instant at) {
        entityManager.createNativeQuery("""
                INSERT INTO scoring_hold (competition_id, competitor_id, criterion_id, held_by_user_id, held_at)
                VALUES (:competitionId, :competitorId, :criterionId, CAST(:userId AS integer), :at)
                ON CONFLICT (competition_id, competitor_id, criterion_id) WHERE released_at IS NULL DO NOTHING
                """)
            .setParameter("competitionId", competitionId)
            .setParameter("competitorId", competitorId)
            .setParameter("criterionId", criterionId)
            .setParameter("userId", userId)
            .setParameter("at", Timestamp.from(at))
            .executeUpdate();
        return findOpen(competitionId, competitorId, criterionId).orElseThrow();
    }

    @Override
    public void release(@NonNull Integer holdId, Integer userId, @NonNull Instant at) {
        entityManager.createNativeQuery("""
                UPDATE scoring_hold SET released_at = :at, released_by_user_id = CAST(:userId AS integer)
                WHERE id = :id AND released_at IS NULL
                """)
            .setParameter("id", holdId)
            .setParameter("userId", userId)
            .setParameter("at", Timestamp.from(at))
            .executeUpdate();
    }

    private static ScoreHold toHold(Object[] row) {
        return ScoreHold.builder()
            .id(integer(row[0]))
            .competitionId(integer(row[1]))
            .competitorId(integer(row[2]))
            .criterionId(integer(row[3]))
            .heldByUserId(integer(row[4]))
            .heldByUsername(text(row[5]))
            .heldAt(instant(row[6]))
            .releasedByUserId(integer(row[7]))
            .releasedAt(instant(row[8]))
            .build();
    }
}
