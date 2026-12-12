package com.arbitaja.backend.competition.core.application.competitor;

import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.model.Competitor;
import com.arbitaja.backend.competition.core.port.in.competitor.GetCompetitorUseCase;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionCompetitorQueryPort;
import com.arbitaja.backend.competition.core.port.out.competitor.CompetitorRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GetCompetitorService implements GetCompetitorUseCase {

  private final CompetitorRepositoryPort competitorRepositoryPort;
  private final CompetitionCompetitorQueryPort competitionCompetitorQueryPort;

    @Override
    public Competitor getCompetitorById(@NonNull Integer id) {
        return competitorRepositoryPort.findById(id).orElseThrow(() -> EntityNotFoundException.competitor(id));
    }

    @Override
    public Set<Competitor> getCompetitorsByCompetitionId(@NonNull Integer id) {
        return competitionCompetitorQueryPort.findByCompetitionId(id).stream()
            .map(competitionCompetitor -> Competitor.builder()
                .id(competitionCompetitor.getId())
                .alias(competitionCompetitor.getAlias())
                .personalData(competitionCompetitor.getPersonalData())
                .publicDisplayNameType(competitionCompetitor.getPublicDisplayNameType())
                .build())
            .collect(Collectors.toSet());

    }

    @Override
    public Set<Competitor> getAllCompetitors() {
        return competitorRepositoryPort.getAllCompetitors()
            .stream()
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    }

    @Override
    public Page<Competitor> getCompetitorsPaged(String search, Pageable pageable) {
        return competitorRepositoryPort.findPaged(search, pageable);
    }
}
