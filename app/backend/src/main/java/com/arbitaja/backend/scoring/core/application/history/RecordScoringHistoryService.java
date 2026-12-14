package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.application.check.PersonScoreHolds;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import com.arbitaja.backend.scoring.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.Reason;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.in.history.RecordScoringHistoryUseCase;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.security.ScoringPermissionGatewayPort;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

/**
 * Application service for recording new scoring history entries.
 *
 * <p>With a personal API key it checks the key first: its competition limit, and RECORD_SCORING_RESULTS for
 * its user in the competition (CheckAccess). Both paths then check, through {@link ScoreRecordingRules},
 * that the competition exists and isn't archived, and that its scores aren't published (decisions/0041.*);
 * that the criterion exists and is part of the competition, the points are within the criterion's bounds
 * and the competitor is enrolled; and that the competition is active. A score for a checked criterion holds it (spec 0023).</p>
 */
@Service
@RequiredArgsConstructor
public class RecordScoringHistoryService implements RecordScoringHistoryUseCase {

    private final ScoreRecordingRules rules;
    private final ScoringHistoryRepositoryPort scoringHistoryRepository;
    private final ScoringPermissionGatewayPort permissionGateway;
    private final ScoringUserLookupPort userLookup;
    private final ScoringAuditPort audit;
    private final PersonScoreHolds holds;
    private final ScoreLockPort scoreLocks;
    private final Clock clock;

    @Override
    @Transactional
    public ScoringHistoryEntry recordScore(@NonNull RecordScoringCommand command) {
        // RBAC first (spec 0005): the key's competition limit, then CheckAccess for its user.
        if (command.getCompetitionLimit() != null && !command.getCompetitionLimit().equals(command.getCompetitionId())) {
            throw ForbiddenException.keyLimitedToOtherCompetition(command.getCompetitionLimit());
        }
        if (!permissionGateway.userHasPermissions(command.getRecordedByUsername(),
            new ScoringPermissionCode[]{ScoringPermissionCode.RECORD_SCORING_RESULTS}, command.getCompetitionId())) {
            throw ForbiddenException.cannotRecordIn(command.getCompetitionId());
        }
        return append(command.getCompetitionId(), command.getCompetitorId(), command.getScoringCriterionId(),
            command.getPoints(), command.getRecordedByUserId(), null).entry();
    }

    @Override
    @Transactional
    public ScoringHistoryEntry recordScoreInApp(@NonNull AddScoreInAppCommand command) {
        Integer userId = ScoringUsers.idOf(userLookup, command.username());
        Recorded recorded = append(command.competitionId(), command.competitorId(), command.criterionId(),
            command.points(), userId, Reason.of(command.reason()));
        Map<String, Object> details = ScoringAuditDetails.ofScore(recorded.competition(), command.competitorId(),
            command.criterionId(), recorded.criterion().getName());
        details.put("score_id", recorded.entry().getId());
        details.put("points", command.points());
        details.put("reason", recorded.entry().getReason());
        audit.record(ScoringAuditAction.SCORE_ADDED_IN_APP, command.competitionId(), details);
        return recorded.entry();
    }

    private record Recorded(ScoringHistoryEntry entry, ScoringCompetition competition, ScoringCriterion criterion) {
    }

    private Recorded append(Integer competitionId, Integer competitorId, Integer criterionId, Double points,
                            Integer userId, String reason) {
        ScoringCompetition competition = rules.competition(competitionId);
        if (competition.isArchived()) {
            // Keys limited to an archived competition are blocked, not revoked (spec 0024).
            throw new StateConflictException("Competition is archived");
        }
        if (competition.isScorePublished()) {
            // Published scores refuse every new score, as they refuse agent outcomes (decisions/0041.*).
            throw StateConflictException.scoresPublished(competition.getName());
        }
        Instant now = Instant.now(clock);
        ScoreRecordingRules.PersonScore score = rules.personScore(competitionId, competitorId, criterionId, points,
            userId, now, reason);
        if (!competition.isActiveAt(now)) {
            throw ValidationException.competitionNotActive();
        }

        // An agent batch waits until this score and its hold are committed (spec 0040).
        scoreLocks.lock(competitionId, competitorId, criterionId);
        ScoringHistoryEntry saved = scoringHistoryRepository.save(score.row());
        holds.holdIfChecked(competitionId, competitorId, criterionId, userId, now);
        return new Recorded(saved, competition, score.criterion());
    }
}
