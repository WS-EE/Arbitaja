package com.arbitaja.backend.scoring.adapter.out.persistence.repository;

import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringHistoryJpaEntity;
import com.arbitaja.backend.scoring.adapter.out.persistence.projection.ScoringDashboardRowProjection;
import com.arbitaja.backend.scoring.adapter.out.persistence.projection.ScoringHistoryWithCriterionProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.sql.Timestamp;
import java.util.List;

public interface ScoringHistoryJpaRepository extends JpaRepository<ScoringHistoryJpaEntity, Integer> {

    /**
     * Single-query running-total dashboard chart.
     *
     * <p>Each scoring event replaces the previous score for the same
     * {@code (competitor, criterion)} pair, so its contribution to the running total
     * is {@code current_points - previous_points_for_same_criterion}. Summing those
     * deltas across all criteria for a competitor in chronological order yields
     * exactly the "sum of latest score per criterion at each timestamp" series,
     * computed entirely in Postgres.</p>
     *
     * <p>The CTE first materialises per-event deltas with {@code LAG}; the outer query
     * then sums them with a second window. Postgres rejects nested window calls in a
     * single SELECT, so the two stages are split.</p>
     *
     * <p>Native query because this {@code LAG}-delta-then-sum pattern is awkward to
     * express in portable JPQL.</p>
     */
    @Query(name = "ScoringHistoryJpaEntity.findRunningTotalsForCompetition", nativeQuery = true)
    List<ScoringDashboardRowProjection> findRunningTotalsForCompetition(
        @Param("competitionId") Integer competitionId,
        @Param("cutoff") Timestamp cutoff
    );

    /**
     * Returns the most recent scoring history row for every (competitor, criterion) pair
     * within a competition in a single query. Uses {@code DISTINCT ON} to pick the latest
     * row per pair in index order, which avoids the per-row correlated subquery cost of the
     * previous approach.
     */
    @Query(name = "ScoringHistoryJpaEntity.findLatestPerCompetitorAndCriterion", nativeQuery = true)
    List<ScoringHistoryWithCriterionProjection> findLatestPerCompetitorAndCriterion(
        @Param("competitionId") Integer competitionId,
        @Param("cutoff") Timestamp cutoff
    );

    /** Every current score of the competition, with who recorded it (spec 0035). */
    @Query(name = "ScoringHistoryJpaEntity.findCurrentInCompetition", nativeQuery = true)
    List<ScoringHistoryWithCriterionProjection> findCurrentInCompetition(@Param("competitionId") Integer competitionId);

    /**
     * Same as {@link #findLatestPerCompetitorAndCriterion} but scoped to a single competitor.
     */
    @Query(name = "ScoringHistoryJpaEntity.findLatestPerCriterionForCompetitor", nativeQuery = true)
    List<ScoringHistoryWithCriterionProjection> findLatestPerCriterionForCompetitor(
        @Param("competitionId") Integer competitionId,
        @Param("competitorId") Integer competitorId,
        @Param("cutoff") Timestamp cutoff
    );

    boolean existsByReplacesId(Integer replacesId);

    /** The row that counts for a competitor and criterion: the latest that no correction replaced. */
    @Query(value = """
        SELECT sh.* FROM scoring_history sh
        WHERE sh.competition_id = :competitionId AND sh.competitor_id = :competitorId
          AND sh.scoring_criteria_id = :criterionId
          AND NOT EXISTS (SELECT 1 FROM scoring_history r WHERE r.replaces_id = sh.id)
        ORDER BY sh.created_at DESC, sh.id DESC
        LIMIT 1
        """, nativeQuery = true)
    List<ScoringHistoryJpaEntity> findCurrent(@Param("competitionId") Integer competitionId,
                                              @Param("competitorId") Integer competitorId,
                                              @Param("criterionId") Integer criterionId);
}
