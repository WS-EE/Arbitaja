package com.arbitaja.backend.competition.adapter.out.persistence.repository;

import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitionCompetitorPersonJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Reads the {@code competition_competitor_person} view (spec 0034). */
public interface CompetitionCompetitorPersonJpaRepository
    extends JpaRepository<CompetitionCompetitorPersonJpaEntity, Integer> {

    List<CompetitionCompetitorPersonJpaEntity> findByCompetitionId(Integer competitionId);
}
