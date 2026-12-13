package com.arbitaja.backend.competition.core.application.competition;

import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.DeletedCompetition;
import com.arbitaja.backend.competition.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.competition.core.port.in.competition.GetCompetitionUseCase;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionCompetitorQueryPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionMembershipPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Application service for competition read operations.
 */
@Service
@RequiredArgsConstructor
public class GetCompetitionService implements GetCompetitionUseCase {

    private final CompetitionRepositoryPort competitionRepository;
    private final CompetitionCompetitorQueryPort competitionCompetitorQuery;
    private final CompetitionMembershipPort competitionMembershipPort;
    private final DeletedDataRetention retention;

    @Override
    public Page<DeletedCompetition> getDeletedCompetitions(Pageable pageable) {
        return competitionRepository.findDeleted(pageable)
            .map(deleted -> deleted.withPurgeDate(retention.purgeDateOf(deleted.deletedAt())));
    }

    @Override
    public List<Competition> getAllCompetitions() {
        return competitionRepository.findAll().stream().map(this::enrichWithCompetitors).toList();
    }

    @Override
    public Competition getCompetitionById(@NonNull Integer id) {
        Competition competition = competitionRepository.findById(id)
            .orElseThrow(() -> EntityNotFoundException.competition(id));
        return enrichWithCompetitors(competition);
    }

    @Override
    public Competition getCompetitionByName(@NonNull String name) {
        Competition competition = competitionRepository.findByName(name)
            .orElseThrow(() -> EntityNotFoundException.competitionByName(name));
        return enrichWithCompetitors(competition);
    }

    @Override
    public Page<Competition> getCompetitionsPaged(String search, Pageable pageable) {
        return competitionRepository.findPaged(search, pageable)
            .map(this::enrichWithCompetitors);
    }

    @Override
    public Page<Competition> getCompetitionsPaged(String search, String status, Pageable pageable) {
        return competitionRepository.findPaged(search, status, pageable)
            .map(this::enrichWithCompetitors);
    }

    @Override
    public List<Competition> getCompetitionsByCompetitorId(@NonNull Integer competitorId) {
        if (!competitionMembershipPort.existsCompetitor(competitorId)) {
            throw EntityNotFoundException.competitor(competitorId);
        }
        return competitionRepository.findByCompetitorId(competitorId).stream()
            .map(this::enrichWithCompetitors)
            .toList();
    }

    private Competition enrichWithCompetitors(Competition competition) {
        competition.setCompetitors(competitionCompetitorQuery.findByCompetitionId(competition.getId()));
        return competition;
    }
}

