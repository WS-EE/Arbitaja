package com.arbitaja.backend.scoring.core.application.criterion;

import com.arbitaja.backend.scoring.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.port.in.criterion.ManageScoringCriterionUseCase;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.CompetitionScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.ScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service for scoring criterion write operations.
 */
@Service
@RequiredArgsConstructor
public class ManageScoringCriterionService implements ManageScoringCriterionUseCase {

    private final ScoringCriterionRepositoryPort scoringCriterionRepository;
    private final CompetitionScoringCriterionRepositoryPort competitionCriterionRepository;
    private final ScoringCompetitionLookupPort competitionLookup;
    private final ScoreLockPort scoreLocks;
    private final DeletedDataRetention retention;

    @Override
    @Transactional
    public ScoringCriterion createScoringCriterion(@NonNull UpsertScoringCriterionCommand command) {
        if (command.getCompetitionId() != null) {
            assertCompetitionChangeable(command.getCompetitionId());
        }

        ScoringCriterion criterion = toDomain(null, command);
        ScoringCriterion saved = scoringCriterionRepository.save(criterion);

        if (command.getCompetitionId() != null) {
            competitionCriterionRepository.linkCriterionToCompetition(command.getCompetitionId(), saved.getId());
        }
        return saved;
    }

    @Override
    @Transactional
    public ScoringCriterion updateScoringCriterion(@NonNull Integer id, @NonNull UpsertScoringCriterionCommand command) {
        scoreLocks.lockCriterionForUpdate(id);
        ScoringCriterion existing = scoringCriterionRepository.findById(id)
            .orElseThrow(() -> EntityNotFoundException.scoringCriterion(id));

        // A total below a score already recorded would leave that score out of range (spec 0017).
        Double newTotal = command.getTotalPoints();
        boolean lowered = newTotal != null && (existing.getTotalPoints() == null || newTotal < existing.getTotalPoints());
        if (lowered) {
            assertNotFrozen(existing);
        }
        if (newTotal != null) {
            scoringCriterionRepository.findHighestRecoverableScore(id)
                .filter(highest -> highest.points() > newTotal)
                .ifPresent(highest -> {
                    throw EntityInUseException.totalBelowRecordedScore(
                        existing.getName(), newTotal, highest.points(), highest.competitionName());
                });
        }

        // A manual criterion never gets a check (spec 0030); one that has a check can't become manual.
        if (Boolean.TRUE.equals(command.getManual()) && !Boolean.TRUE.equals(existing.getManual())
            && scoringCriterionRepository.countChecks(id) > 0) {
            throw EntityInUseException.manualWithChecks(existing.getName());
        }

        existing.setName(command.getName());
        existing.setDescription(command.getDescription());
        existing.setManual(command.getManual());
        existing.setTotalPoints(command.getTotalPoints());
        existing.setExpectedResult(command.getExpectedResult());
        existing.setVisibilityLevel(command.getVisibilityLevel());

        return scoringCriterionRepository.save(existing);
    }

    @Override
    @Transactional
    public void deleteScoringCriterion(@NonNull Integer id) {
        scoreLocks.lockCriterionForUpdate(id);
        ScoringCriterion criterion = scoringCriterionRepository.findById(id)
            .orElseThrow(() -> EntityNotFoundException.scoringCriterion(id));
        if (scoringCriterionRepository.hasScoringHistory(id)) {
            throw EntityInUseException.criterionHasScores(criterion.getName());
        }
        long checks = scoringCriterionRepository.countChecks(id);
        if (checks > 0) {
            throw EntityInUseException.criterionHasChecks(criterion.getName(), checks);
        }
        assertNotFrozen(criterion);
        scoringCriterionRepository.deleteById(id);
    }

    @Override
    @Transactional
    public void addScoringCriterionToCompetition(@NonNull Integer competitionId, @NonNull Integer criterionId) {
        scoreLocks.lockCriterionForUpdate(criterionId);
        assertCompetitionChangeable(competitionId);
        if (scoringCriterionRepository.findById(criterionId).isEmpty()) {
            throw EntityNotFoundException.scoringCriterion(criterionId);
        }
        competitionCriterionRepository.linkCriterionToCompetition(competitionId, criterionId);
    }

    @Override
    @Transactional
    public void removeScoringCriterionFromCompetition(@NonNull Integer competitionId, @NonNull Integer criterionId) {
        scoreLocks.lockCriterionForUpdate(criterionId);
        assertCompetitionChangeable(competitionId);
        if (scoringCriterionRepository.findById(criterionId).isEmpty()) {
            throw EntityNotFoundException.scoringCriterion(criterionId);
        }
        competitionCriterionRepository.unlinkCriterionFromCompetition(competitionId, criterionId);
    }

    /** An archived competition's criteria links can't change (spec 0024); a deleted one is not found. */
    private void assertCompetitionChangeable(Integer competitionId) {
        // Take the competition lock before saving a new criterion or changing an existing link.
        competitionLookup.findForRoutingChange(competitionId)
            .orElseThrow(() -> EntityNotFoundException.competition(competitionId))
            .assertNotArchived();
    }

    /**
     * A criterion an archived or deleted competition links can't have its total lowered or be deleted
     * (spec 0024): the archived results would change.
     */
    private void assertNotFrozen(ScoringCriterion criterion) {
        scoringCriterionRepository.findArchivedOrDeletedCompetitionsLinking(criterion.getId()).stream().findFirst()
            .ifPresent(frozen -> {
                if (frozen.isDeleted()) {
                    throw EntityInUseException.criterionInDeletedCompetition(criterion.getName(), frozen.name(),
                        retention.purgeDayOf(frozen.deletedAt()));
                }
                throw StateConflictException.archived(frozen.name());
            });
    }

    private ScoringCriterion toDomain(Integer id, UpsertScoringCriterionCommand command) {
        return ScoringCriterion.builder()
            .id(id)
            .name(command.getName())
            .description(command.getDescription())
            .manual(command.getManual())
            .totalPoints(command.getTotalPoints())
            .expectedResult(command.getExpectedResult())
            .visibilityLevel(command.getVisibilityLevel())
            .build();
    }
}
