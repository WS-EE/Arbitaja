package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;
import com.arbitaja.backend.scoring.adapter.out.persistence.mapper.ScoringPersistenceMapper;
import com.arbitaja.backend.scoring.adapter.out.persistence.repository.ScoringCompetitionLookupJpaRepository;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import jakarta.persistence.EntityManager;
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
    private final EntityManager entityManager;

    @Override
    public Optional<ScoringCompetition> findById(@NonNull Integer competitionId) {
        return repository.findByIdAndDeletedAtIsNull(competitionId).map(mapper::toDomain);
    }

    @Override
    public Optional<ScoringCompetition> findForScoring(@NonNull Integer competitionId) {
        return lockedCompetition(competitionId, "FOR SHARE");
    }

    @Override
    public Optional<ScoringCompetition> findForRoutingChange(@NonNull Integer competitionId) {
        return lockedCompetition(competitionId, "FOR NO KEY UPDATE");
    }

    private Optional<ScoringCompetition> lockedCompetition(Integer competitionId, String lock) {
        // Read scalar values because authorization may have cached an earlier entity. Routing changes
        // must wait for scores and assignments, but need not block foreign key checks.
        Object[] row = (Object[]) entityManager.createNativeQuery("""
                SELECT name, start_time, end_time, score_showtime, publish_scores, archived_at, agent_scoring_closed_at
                FROM competition WHERE id = :id AND deleted_at IS NULL
                """ + lock)
            .setParameter("id", competitionId)
            .getSingleResultOrNull();
        return Optional.ofNullable(row).map(r -> ScoringCompetition.builder()
            .id(competitionId)
            .name(NativeValues.text(r[0]))
            .startTime(NativeValues.timestamp(r[1]))
            .endTime(NativeValues.timestamp(r[2]))
            .scoreShowtime(NativeValues.timestamp(r[3]))
            .publishScores(NativeValues.bool(r[4]))
            .archivedAt(NativeValues.instant(r[5]))
            .agentScoringClosedAt(NativeValues.instant(r[6]))
            .build());
    }

    @Override
    public boolean existsById(@NonNull Integer competitionId) {
        return repository.existsByIdAndDeletedAtIsNull(competitionId);
    }
}
