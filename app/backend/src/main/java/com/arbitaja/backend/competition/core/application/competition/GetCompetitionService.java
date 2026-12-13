package com.arbitaja.backend.competition.core.application.competition;

import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.exception.ValidationException;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.DeletedCompetition;
import com.arbitaja.backend.competition.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.competition.core.domain.model.ScoresOutsideTimes;
import com.arbitaja.backend.competition.core.port.in.competition.GetCompetitionUseCase;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionCompetitorQueryPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionMembershipPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionScoreTimesPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Application service for competition read operations.
 */
@Service
@RequiredArgsConstructor
public class GetCompetitionService implements GetCompetitionUseCase {

    /** The values of the {@code status} filter; blank means all. */
    private static final List<String> STATUSES = List.of("all", "upcoming", "ongoing", "finished");

    private final CompetitionRepositoryPort competitionRepository;
    private final CompetitionCompetitorQueryPort competitionCompetitorQuery;
    private final CompetitionMembershipPort competitionMembershipPort;
    private final DeletedDataRetention retention;
    private final CompetitionScoreTimesPort scoreTimes;

    @Override
    public Page<DeletedCompetition> getDeletedCompetitions(Pageable pageable) {
        return competitionRepository.findDeleted(pageable)
            .map(deleted -> deleted.withPurgeDate(retention.purgeDateOf(deleted.deletedAt())));
    }

    @Override
    public ScoresOutsideTimes getScoresOutsideTimes(@NonNull Integer id, Instant start, Instant end) {
        competitionRepository.findById(id).orElseThrow(() -> EntityNotFoundException.competition(id));
        Competition.builder()
            .startTime(start == null ? null : Timestamp.from(start))
            .endTime(end == null ? null : Timestamp.from(end))
            .build()
            .validateTimes();
        return scoreTimes.findScoresOutside(id, start, end);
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
        if (status != null && !status.isBlank() && !STATUSES.contains(status.toLowerCase(Locale.ROOT))) {
            throw ValidationException.unknownStatus();
        }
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

