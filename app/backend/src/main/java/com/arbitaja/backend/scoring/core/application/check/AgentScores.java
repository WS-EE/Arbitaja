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
 * target host and the run's standard output; only when the points differ from the current score. Callers
 * check first that agent scores record now and that no judge holds the criterion.
 */
@Component
@RequiredArgsConstructor
public class AgentScores {

    private final ScoringHistoryRepositoryPort history;

    public Optional<ScoringHistoryEntry> recordIfChanged(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                                         @NonNull ScoringCriterion criterion, @NonNull ScoringCheck check,
                                                         @NonNull Double points, @NonNull Integer agentUserId,
                                                         String stdout, @NonNull Instant now) {
        Optional<ScoringHistoryEntry> current = history.findCurrent(competitionId, competitorId, criterion.getId());
        if (current.isPresent() && current.get().getPointsGiven() != null
            && Double.compare(current.get().getPointsGiven(), points) == 0) {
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
            .result(CheckRun.cut(stdout))
            .build()));
    }
}
