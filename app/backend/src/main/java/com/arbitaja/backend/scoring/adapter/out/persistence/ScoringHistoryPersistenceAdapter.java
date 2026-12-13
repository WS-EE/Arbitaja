package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringHistoryJpaEntity;
import com.arbitaja.backend.scoring.adapter.out.persistence.mapper.ScoringPersistenceMapper;
import com.arbitaja.backend.scoring.adapter.out.persistence.projection.ScoringDashboardRowProjection;
import com.arbitaja.backend.scoring.adapter.out.persistence.repository.ScoringHistoryJpaRepository;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.model.DashboardResultRow;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringDashboardQueryPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Persistence adapter for scoring history. Backs both the write port (saving new entries)
 * and the optimised dashboard read port that drives the dashboard endpoints with three
 * single-query operations rather than per-competitor / per-criterion loops.
 */
@Component
@RequiredArgsConstructor
@Log4j2
public class ScoringHistoryPersistenceAdapter implements ScoringHistoryRepositoryPort, ScoringDashboardQueryPort {

    private final ScoringHistoryJpaRepository scoringHistoryRepository;
    private final ScoringPersistenceMapper mapper;

    @Override
    public ScoringHistoryEntry save(@NonNull ScoringHistoryEntry entry) {
        ScoringHistoryJpaEntity entity = mapper.toEntity(entry);
        ScoringHistoryJpaEntity saved = scoringHistoryRepository.save(entity);
        return mapper.toDomain(saved, entry.getScoringCriterionName());
    }

    @Override
    public ScoringHistoryEntry saveCorrection(@NonNull ScoringHistoryEntry correction) {
        try {
            ScoringHistoryJpaEntity saved = scoringHistoryRepository.saveAndFlush(mapper.toEntity(correction));
            return mapper.toDomain(saved, correction.getScoringCriterionName());
        } catch (DataIntegrityViolationException e) {
            // The unique replaces_id: someone else corrected the same row first (spec 0024).
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("scoring_history_replaces_unique")) {
                throw StateConflictException.correctedMeanwhile();
            }
            throw e;
        }
    }

    @Override
    public Optional<ScoringHistoryEntry> findById(@NonNull Integer id) {
        return scoringHistoryRepository.findById(id).map(entity -> mapper.toDomain(entity, null));
    }

    @Override
    public boolean isReplaced(@NonNull Integer id) {
        return scoringHistoryRepository.existsByReplacesId(id);
    }

    @Override
    public Optional<ScoringHistoryEntry> findCurrent(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                                     @NonNull Integer criterionId) {
        return scoringHistoryRepository.findCurrent(competitionId, competitorId, criterionId).stream().findFirst()
            .map(entity -> mapper.toDomain(entity, null));
    }

    @Override
    public List<DashboardResultRow> findHistoryForCompetition(@NonNull Integer competitionId, @NonNull Timestamp cutoff) {
        List<ScoringDashboardRowProjection> row = scoringHistoryRepository.findRunningTotalsForCompetition(competitionId, cutoff);
        List<DashboardResultRow> result = new ArrayList<>(row.size());
        for (ScoringDashboardRowProjection projection : row) {
            result.add(mapper.toDomain(projection));
        }
        return result;
    }

    @Override
    public List<ScoringHistoryEntry> findCurrentInCompetition(@NonNull Integer competitionId) {
        return scoringHistoryRepository.findCurrentInCompetition(competitionId).stream()
            .map(mapper::toDomain)
            .toList();
    }

    @Override
    public List<ScoringHistoryEntry> findLatestPerCompetitorAndCriterion(@NonNull Integer competitionId, @NonNull Timestamp cutoff) {
        return scoringHistoryRepository.findLatestPerCompetitorAndCriterion(competitionId, cutoff).stream()
            .map(mapper::toDomain)
            .toList();
    }

    @Override
    public List<ScoringHistoryEntry> findLatestPerCriterionForCompetitor(@NonNull Integer competitionId, @NonNull Integer competitorId, @NonNull Timestamp cutoff) {
        return scoringHistoryRepository.findLatestPerCriterionForCompetitor(competitionId, competitorId, cutoff).stream()
            .map(mapper::toDomain)
            .toList();
    }
}
