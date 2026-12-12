package com.arbitaja.backend.competition.adapter.out.purge;

import com.arbitaja.backend.competition.core.port.out.purge.ScoringDataPurgePort;
import com.arbitaja.backend.scoring.core.port.in.purge.PurgeScoringDataUseCase;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;

/**
 * Calls the scoring module's purge in-port (spec 0024). The scoring module must not depend on this one, so
 * the purge job lives here and reaches scoring through this gateway.
 */
@Component
@RequiredArgsConstructor
public class ScoringDataPurgeGatewayAdapter implements ScoringDataPurgePort {

    private final PurgeScoringDataUseCase scoringPurge;

    @Override
    public PurgedScoring purgeCompetition(@NonNull Integer competitionId) {
        PurgeScoringDataUseCase.PurgedCompetition purged = scoringPurge.purgeCompetition(competitionId);
        return new PurgedScoring(purged.scores(), purged.criterionIds(), purged.agentUserIds());
    }

    @Override
    public long purgeUnusedCriteria(@NonNull Collection<Integer> criterionIds) {
        return scoringPurge.purgeUnusedCriteria(criterionIds);
    }

    @Override
    public long purgeDeletedScoresBefore(@NonNull Instant cutoff) {
        return scoringPurge.purgeDeletedScoresBefore(cutoff);
    }
}
