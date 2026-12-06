package com.arbitaja.backend.scoring.adapter.out.persistence.repository;

import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringCriterionJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScoringCriterionJpaRepository extends JpaRepository<ScoringCriterionJpaEntity, Integer> {
    Page<ScoringCriterionJpaEntity> findByNameContainingIgnoreCase(String search, Pageable pageable);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM scoring_history sh WHERE sh.scoring_criteria_id = :criterionId)",
        nativeQuery = true)
    boolean existsScoringHistoryForCriterion(@Param("criterionId") Integer criterionId);

    @Modifying
    @Query("DELETE FROM CompetitionScoringCriterionJpaEntity csc WHERE csc.criteriaId = :criterionId")
    void deleteCompetitionLinks(@Param("criterionId") Integer criterionId);
}
