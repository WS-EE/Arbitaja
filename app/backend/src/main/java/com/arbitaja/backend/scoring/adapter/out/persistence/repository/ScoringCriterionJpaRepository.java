package com.arbitaja.backend.scoring.adapter.out.persistence.repository;

import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringCriterionJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ScoringCriterionJpaRepository extends JpaRepository<ScoringCriterionJpaEntity, Integer> {
    Page<ScoringCriterionJpaEntity> findByNameContainingIgnoreCase(String search, Pageable pageable);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM scoring_history WHERE scoring_criteria_id = :criterionId UNION ALL SELECT 1 FROM scoring_history_deleted WHERE scoring_criteria_id = :criterionId)",
        nativeQuery = true)
    boolean existsScoringHistoryForCriterion(@Param("criterionId") Integer criterionId);

    @Query(value = "SELECT count(*) FROM scoring_check c WHERE c.criterion_id = :criterionId", nativeQuery = true)
    long countChecksForCriterion(@Param("criterionId") Integer criterionId);

    /** A delete can expose an older score. A restore can bring back an entire correction chain. */
    @Query(value = """
        SELECT scores.points_given, c.name
        FROM (
            SELECT h.points_given, h.competition_id FROM scoring_history h
            WHERE h.scoring_criteria_id = :criterionId AND h.competitor_id IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM scoring_history r WHERE r.replaces_id = h.id)
            UNION ALL
            SELECT d.points_given, d.competition_id FROM scoring_history_deleted d
            WHERE d.scoring_criteria_id = :criterionId AND d.competitor_id IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM scoring_history_deleted r WHERE r.replaces_id = d.id)
        ) scores
        JOIN competition c ON c.id = scores.competition_id
        ORDER BY scores.points_given DESC NULLS LAST
        LIMIT 1
        """, nativeQuery = true)
    List<Object[]> findHighestRecoverableScore(@Param("criterionId") Integer criterionId);

    // Lock even the live competitions before filtering: they must stay live until the criterion
    // change commits. Take locks in id order for criteria shared across several competitions.
    @Query(value = """
        WITH linked AS MATERIALIZED (
            SELECT c.id, c.name, c.archived_at, c.deleted_at FROM competition c
            JOIN competition_scoring_criteria csc ON csc.competition_id = c.id
            WHERE csc.criteria_id = :criterionId ORDER BY c.id FOR SHARE OF c
        )
        SELECT name, deleted_at FROM linked WHERE archived_at IS NOT NULL OR deleted_at IS NOT NULL
        ORDER BY deleted_at IS NULL, id
        """, nativeQuery = true)
    List<Object[]> findArchivedOrDeletedCompetitionsLinking(@Param("criterionId") Integer criterionId);

    @Modifying
    @Query("DELETE FROM CompetitionScoringCriterionJpaEntity csc WHERE csc.criteriaId = :criterionId")
    void deleteCompetitionLinks(@Param("criterionId") Integer criterionId);
}
