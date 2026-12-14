package com.arbitaja.backend.scoring.core.application.purge;

import com.arbitaja.backend.scoring.core.port.in.purge.PurgeScoringDataUseCase;
import com.arbitaja.backend.scoring.core.port.out.purge.ScoringPurgeRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * The scoring part of the purge (spec 0024), also used to delete a competition without scores (spec 0041). It
 * only runs inside the caller's transaction, so a failure anywhere rolls the whole competition back.
 */
@Service
@RequiredArgsConstructor
public class PurgeScoringDataService implements PurgeScoringDataUseCase {

    private final ScoringPurgeRepositoryPort purgeRepository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public PurgedCompetition purgeCompetition(@NonNull Integer competitionId) {
        List<Integer> criteria = purgeRepository.findLinkedCriterionIds(competitionId);
        List<Integer> agentUsers = purgeRepository.findAgentUserIds(competitionId);
        long scores = purgeRepository.deleteCompetitionData(competitionId);
        return new PurgedCompetition(scores, criteria, agentUsers);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long purgeUnusedCriteria(@NonNull Collection<Integer> criterionIds) {
        return criterionIds.isEmpty() ? 0 : purgeRepository.deleteUnusedCriteria(criterionIds);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long purgeDeletedScoresBefore(@NonNull Instant cutoff) {
        return purgeRepository.deleteDeletedScoresBefore(cutoff);
    }
}
