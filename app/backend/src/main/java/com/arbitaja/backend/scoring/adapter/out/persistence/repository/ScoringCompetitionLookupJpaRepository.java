package com.arbitaja.backend.scoring.adapter.out.persistence.repository;

import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringCompetitionJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ScoringCompetitionLookupJpaRepository extends JpaRepository<ScoringCompetitionJpaEntity, Integer> {

    /** Deleted competitions are hidden everywhere until the purge (spec 0024). */
    Optional<ScoringCompetitionJpaEntity> findByIdAndDeletedAtIsNull(Integer id);

    boolean existsByIdAndDeletedAtIsNull(Integer id);
}
