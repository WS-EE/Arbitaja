package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.port.out.criterion.CompetitionScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.ScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitorLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * The checks every way of recording a score shares, so they can't drift apart (specs 0023, 0024):
 * {@code POST /v2/scoring/history}, the Add score form, Set points and agent outcomes. Each answers 404
 * with the messages {@code docs/app/add_history.md} documents.
 */
@Component
@RequiredArgsConstructor
public class ScoreRecordingRules {

    private final ScoringCompetitionLookupPort competitionLookup;
    private final ScoringCompetitorLookupPort competitorLookup;
    private final ScoringCriterionRepositoryPort criterionRepository;
    private final CompetitionScoringCriterionRepositoryPort competitionCriterionRepository;

    public record Target(ScoringCompetition competition, ScoringCriterion criterion, Integer competitorId) {
    }

    public ScoringCompetition competition(@NonNull Integer competitionId) {
        return competitionLookup.findById(competitionId)
            .orElseThrow(() -> EntityNotFoundException.competition(competitionId));
    }

    /** The criterion exists and is linked to the competition (spec 0017). */
    public ScoringCriterion linkedCriterion(@NonNull Integer competitionId, @NonNull Integer criterionId) {
        ScoringCriterion criterion = criterionRepository.findById(criterionId)
            .orElseThrow(() -> EntityNotFoundException.scoringCriterion(criterionId));
        if (!competitionCriterionRepository.isLinked(competitionId, criterionId)) {
            throw EntityNotFoundException.criterionNotInCompetition(competitionId, criterionId);
        }
        return criterion;
    }

    public Optional<ScoringCriterion> criterion(@NonNull Integer criterionId) {
        return criterionRepository.findById(criterionId);
    }

    /** The criterion if a check may score it: linked to the competition and not manual (spec 0023). */
    public Optional<ScoringCriterion> checkableCriterion(@NonNull Integer competitionId, @NonNull Integer criterionId) {
        return criterionRepository.findById(criterionId)
            .filter(criterion -> !criterion.isManualOnly())
            .filter(criterion -> competitionCriterionRepository.isLinked(competitionId, criterionId));
    }

    public boolean isEnrolled(@NonNull Integer competitionId, @NonNull Integer competitorId) {
        return competitorLookup.isCompetitorInCompetition(competitionId, competitorId);
    }

    /** The competitor exists and is enrolled in the competition. */
    public void enrolledCompetitor(@NonNull Integer competitionId, @NonNull Integer competitorId) {
        if (competitorLookup.findById(competitorId).isEmpty()) {
            throw EntityNotFoundException.competitor(competitorId);
        }
        if (!competitorLookup.isCompetitorInCompetition(competitionId, competitorId)) {
            throw EntityNotFoundException.competitorInCompetition(competitionId, competitorId);
        }
    }
}
