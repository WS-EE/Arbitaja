package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.scoring.adapter.out.persistence.mapper.ScoringPersistenceMapper;
import com.arbitaja.backend.scoring.adapter.out.persistence.repository.ScoringCompetitorLookupJpaRepository;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetitor;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitorLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Persistence adapter that loads competitor projections for scoring use cases.
 */
@Component
@RequiredArgsConstructor
public class ScoringCompetitorLookupPersistenceAdapter implements ScoringCompetitorLookupPort {

    private final ScoringCompetitorLookupJpaRepository repository;
    private final ScoringPersistenceMapper mapper;

    @Override
    public Optional<ScoringCompetitor> findById(@NonNull Integer competitorId) {
        return repository.findPersonById(competitorId).map(mapper::toDomain);
    }

    @Override
    public Optional<ScoringCompetitor> findInCompetition(@NonNull Integer competitionId, @NonNull Integer competitorId) {
        return repository.findInCompetition(competitionId, competitorId).map(mapper::toDomain);
    }

    @Override
    public List<ScoringCompetitor> findByCompetitionId(@NonNull Integer competitionId) {
        return repository.findByCompetitionId(competitionId).stream()
            .map(mapper::toDomain)
            .toList();
    }

    @Override
    public boolean isCompetitorInCompetition(@NonNull Integer competitionId, @NonNull Integer competitorId) {
        return repository.existsCompetitorInCompetition(competitionId, competitorId);
    }
}
