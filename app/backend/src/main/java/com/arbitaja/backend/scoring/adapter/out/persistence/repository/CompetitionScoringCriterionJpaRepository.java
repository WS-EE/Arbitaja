package com.arbitaja.backend.scoring.adapter.out.persistence.repository;

import com.arbitaja.backend.scoring.adapter.out.persistence.entity.CompetitionScoringCriterionJpaEntity;
import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringCriterionJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CompetitionScoringCriterionJpaRepository extends JpaRepository<CompetitionScoringCriterionJpaEntity, Integer> {

    @Query("""
        SELECT sc FROM ScoringCriterionJpaEntity sc
        WHERE sc.id IN (
            SELECT csc.criteriaId FROM CompetitionScoringCriterionJpaEntity csc
            WHERE csc.competitionId = :competitionId
        )
    """)
    List<ScoringCriterionJpaEntity> findCriteriaByCompetitionId(Integer competitionId);

    boolean existsByCompetitionIdAndCriteriaId(Integer competitionId, Integer criteriaId);

    @Modifying
    @Query("DELETE FROM CompetitionScoringCriterionJpaEntity csc WHERE csc.competitionId = :competitionId AND csc.criteriaId = :criteriaId")
    void deleteByCompetitionIdAndCriteriaId(Integer competitionId, Integer criteriaId);
}
