package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckRun;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

/**
 * Records an agent's points as a scoring history row (spec 0023), as the agent's user, with the check, its
 * target host and the run's output and id (spec 0035); only when the points differ from the current score. Callers
 * check first that agent scores record now and that no judge holds the criterion.
 */
@Component
@RequiredArgsConstructor
public class AgentScores {

    private final ScoringHistoryRepositoryPort history;

    public Optional<ScoringHistoryEntry> recordIfChanged(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                                         @NonNull ScoringCriterion criterion, @NonNull ScoringCheck check,
                                                         @NonNull Double points, @NonNull Integer agentUserId,
                                                         @NonNull CheckRun run, @NonNull Instant now) {
        Double current = history.findCurrent(competitionId, competitorId, criterion.getId())
            .map(ScoringHistoryEntry::getPointsGiven).orElse(null);
        return recordIfChanged(competitionId, competitorId, criterion, check, points, agentUserId, run, now, current);
    }

    /** The same, with the current points already known (a batch of outcomes loads them at once). */
    public Optional<ScoringHistoryEntry> recordIfChanged(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                                         @NonNull ScoringCriterion criterion, @NonNull ScoringCheck check,
                                                         @NonNull Double points, @NonNull Integer agentUserId,
                                                         @NonNull CheckRun run, @NonNull Instant now, Double currentPoints) {
        if (currentPoints != null && Double.compare(currentPoints, points) == 0) {
            return Optional.empty();
        }
        return Optional.of(history.save(ScoringHistoryEntry.builder()
            .competitionId(competitionId)
            .competitorId(competitorId)
            .scoringCriterionId(criterion.getId())
            .scoringCriterionName(criterion.getName())
            .pointsGiven(points)
            .createdAt(Timestamp.from(now))
            .addedByUserId(agentUserId)
            .scoringCheckId(check.getId())
            .scoringHostId(check.getTargetHostId())
            .build()
            .withRunOutput(run)));
    }
}
