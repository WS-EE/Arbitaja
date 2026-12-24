package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.out.criterion.CompetitionScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.ScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitorLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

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

    public ScoringCompetition competition(@NonNull Integer competitionId) {
        return competitionLookup.findById(competitionId)
            .orElseThrow(() -> EntityNotFoundException.competition(competitionId));
    }

    /** Take this shared lock after the score or history row locks, before changing scores. */
    public ScoringCompetition competitionForScoring(@NonNull Integer competitionId) {
        return competitionLookup.findForScoring(competitionId)
            .orElseThrow(() -> EntityNotFoundException.competition(competitionId));
    }

    /** Hold a shared lock through setup changes so an archive or deletion waits for them. */
    public ScoringCompetition changeableCompetition(@NonNull Integer competitionId) {
        ScoringCompetition competition = competitionForScoring(competitionId);
        competition.assertNotArchived();
        return competition;
    }

    /** Lock before changing agent routing or opening or closing agent scoring on the competition itself. */
    public ScoringCompetition competitionForRoutingChange(@NonNull Integer competitionId) {
        ScoringCompetition competition = competitionLookup.findForRoutingChange(competitionId)
            .orElseThrow(() -> EntityNotFoundException.competition(competitionId));
        competition.assertNotArchived();
        return competition;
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

    /** Every criterion a check may score in the competition, by id: linked and not manual, in one query. */
    public Map<Integer, ScoringCriterion> checkableCriteria(@NonNull Integer competitionId) {
        return competitionCriterionRepository.findCriteriaForCompetition(competitionId).stream()
            .filter(criterion -> !criterion.isManualOnly())
            .collect(Collectors.toMap(ScoringCriterion::getId, criterion -> criterion, (a, b) -> a));
    }

    public boolean isEnrolled(@NonNull Integer competitionId, @NonNull Integer competitorId) {
        return competitorLookup.isCompetitorInCompetition(competitionId, competitorId);
    }

    /** A score a person records, checked and built in one place (spec 0032). */
    public record PersonScore(ScoringCriterion criterion, ScoringHistoryEntry row) {
    }

    /**
     * A person's score for a competitor and criterion: the criterion is linked, the points are within its
     * total, the competitor is enrolled (in that order, each 404 or 400 as documented), and the row to save.
     * The caller checks the competition's state first and saves the row.
     */
    public PersonScore personScore(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                   @NonNull Integer criterionId, @NonNull Double points, @NonNull Integer userId,
                                   @NonNull Instant now, String reason) {
        ScoringCriterion criterion = linkedCriterion(competitionId, criterionId);
        criterion.checkPoints(points);
        enrolledCompetitor(competitionId, competitorId);
        return new PersonScore(criterion, ScoringHistoryEntry.builder()
            .competitionId(competitionId)
            .competitorId(competitorId)
            .scoringCriterionId(criterionId)
            .scoringCriterionName(criterion.getName())
            .pointsGiven(points)
            .createdAt(Timestamp.from(now))
            .addedByUserId(userId)
            .reason(reason)
            .build());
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
