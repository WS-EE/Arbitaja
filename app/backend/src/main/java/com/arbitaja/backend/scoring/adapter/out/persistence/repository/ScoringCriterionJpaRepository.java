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

    /** Rows of (points, competition name): the highest latest-per-competitor score, at most one row. */
    @Query(value = """
        SELECT latest.points_given, c.name
        FROM (
            SELECT DISTINCT ON (sh.competition_id, sh.competitor_id) sh.points_given, sh.competition_id
            FROM scoring_history sh
            WHERE sh.scoring_criteria_id = :criterionId AND sh.competitor_id IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM scoring_history r WHERE r.replaces_id = sh.id)
            ORDER BY sh.competition_id, sh.competitor_id, sh.created_at DESC, sh.id DESC
        ) latest
        JOIN competition c ON c.id = latest.competition_id
        ORDER BY latest.points_given DESC
        LIMIT 1
        """, nativeQuery = true)
    List<Object[]> findHighestCurrentScore(@Param("criterionId") Integer criterionId);

    @Query(value = """
        SELECT c.name, c.deleted_at FROM competition c
        JOIN competition_scoring_criteria csc ON csc.competition_id = c.id
        WHERE csc.criteria_id = :criterionId AND (c.archived_at IS NOT NULL OR c.deleted_at IS NOT NULL)
        ORDER BY c.deleted_at IS NULL, c.id
        """, nativeQuery = true)
    List<Object[]> findArchivedOrDeletedCompetitionsLinking(@Param("criterionId") Integer criterionId);

    @Modifying
    @Query("DELETE FROM CompetitionScoringCriterionJpaEntity csc WHERE csc.criteriaId = :criterionId")
    void deleteCompetitionLinks(@Param("criterionId") Integer criterionId);
}
