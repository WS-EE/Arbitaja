package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.scoring.adapter.out.persistence.mapper.ScoringPersistenceMapper;
import com.arbitaja.backend.scoring.adapter.out.persistence.repository.ScoringCompetitionLookupJpaRepository;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Persistence adapter that loads competition projections for scoring use cases.
 */
@Component
@RequiredArgsConstructor
public class ScoringCompetitionLookupPersistenceAdapter implements ScoringCompetitionLookupPort {

    private final ScoringCompetitionLookupJpaRepository repository;
    private final ScoringPersistenceMapper mapper;

    @Override
    public Optional<ScoringCompetition> findById(@NonNull Integer competitionId) {
        return repository.findByIdAndDeletedAtIsNull(competitionId).map(mapper::toDomain);
    }

    @Override
    public boolean existsById(@NonNull Integer competitionId) {
        return repository.existsByIdAndDeletedAtIsNull(competitionId);
    }
}
