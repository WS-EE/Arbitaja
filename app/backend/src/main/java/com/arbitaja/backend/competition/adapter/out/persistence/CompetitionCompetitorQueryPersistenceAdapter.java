package com.arbitaja.backend.competition.adapter.out.persistence;

import com.arbitaja.backend.competition.adapter.out.persistence.mapper.CompetitionPersistenceMapper;
import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitionCompetitorPersonJpaRepository;
import com.arbitaja.backend.competition.core.domain.model.CompetitionCompetitor;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionCompetitorQueryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Loads competition competitor summaries from competition persistence.
 */
@Component
@RequiredArgsConstructor
public class CompetitionCompetitorQueryPersistenceAdapter implements CompetitionCompetitorQueryPort {

    private final CompetitionCompetitorPersonJpaRepository people;
    private final CompetitionPersistenceMapper mapper;

    @Override
    public Set<CompetitionCompetitor> findByCompetitionId(@NonNull Integer competitionId) {
        return mapper.toDomainCompetitors(people.findByCompetitionId(competitionId));
    }
}

