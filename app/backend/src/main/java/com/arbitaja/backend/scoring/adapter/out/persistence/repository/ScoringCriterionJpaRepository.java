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

    @Query(value = "SELECT EXISTS (SELECT 1 FROM scoring_history sh WHERE sh.scoring_criteria_id = :criterionId)",
        nativeQuery = true)
    boolean existsScoringHistoryForCriterion(@Param("criterionId") Integer criterionId);

    /** Rows of (points, competition name): the highest latest-per-competitor score, at most one row. */
    @Query(value = """
        SELECT latest.points_given, c.name
        FROM (
            SELECT DISTINCT ON (sh.competition_id, sh.competitor_id) sh.points_given, sh.competition_id
            FROM scoring_history sh
            WHERE sh.scoring_criteria_id = :criterionId AND sh.competitor_id IS NOT NULL
            ORDER BY sh.competition_id, sh.competitor_id, sh.created_at DESC, sh.id DESC
        ) latest
        JOIN competition c ON c.id = latest.competition_id
        ORDER BY latest.points_given DESC
        LIMIT 1
        """, nativeQuery = true)
    List<Object[]> findHighestCurrentScore(@Param("criterionId") Integer criterionId);

    @Modifying
    @Query("DELETE FROM CompetitionScoringCriterionJpaEntity csc WHERE csc.criteriaId = :criterionId")
    void deleteCompetitionLinks(@Param("criterionId") Integer criterionId);
}
