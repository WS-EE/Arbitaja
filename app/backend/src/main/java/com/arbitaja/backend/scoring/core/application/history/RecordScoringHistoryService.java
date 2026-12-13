package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.application.check.PersonScoreHolds;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import com.arbitaja.backend.scoring.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.scoring.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.in.history.RecordScoringHistoryUseCase;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.security.ScoringPermissionGatewayPort;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Application service for recording new scoring history entries.
 *
 * <p>With a personal API key it checks the key first: its competition limit, and RECORD_SCORING_RESULTS for
 * its user in the competition (CheckAccess). Both paths then check, through {@link ScoreRecordingRules},
 * that the competition exists and isn't archived, that the criterion exists and is part of the
 * competition, the points are within the criterion's bounds, that the competitor is enrolled, and that
 * the competition is active. A score for a checked criterion holds it (spec 0023).</p>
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
            command.getPoints(), command.getRecordedByUserId()).entry();
    }

    @Override
    @Transactional
    public ScoringHistoryEntry recordScoreInApp(@NonNull AddScoreInAppCommand command) {
        Integer userId = userLookup.findUserId(command.username()).orElseThrow(AuthenticationRequiredException::new);
        Recorded recorded = append(command.competitionId(), command.competitorId(), command.criterionId(),
            command.points(), userId);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", recorded.competition().getName());
        details.put("score_id", recorded.entry().getId());
        details.put("competitor_id", command.competitorId());
        details.put("criterion_id", command.criterionId());
        details.put("criterion_name", recorded.criterion().getName());
        details.put("points", command.points());
        audit.record(ScoringAuditAction.SCORE_ADDED_IN_APP, command.competitionId(), details);
        return recorded.entry();
    }

    private record Recorded(ScoringHistoryEntry entry, ScoringCompetition competition, ScoringCriterion criterion) {
    }

    private Recorded append(Integer competitionId, Integer competitorId, Integer criterionId, Double points,
                            Integer userId) {
        ScoringCompetition competition = rules.competition(competitionId);
        if (competition.isArchived()) {
            // Keys limited to an archived competition are blocked, not revoked (spec 0024).
            throw new StateConflictException("Competition is archived");
        }
        ScoringCriterion criterion = rules.linkedCriterion(competitionId, criterionId);
        criterion.checkPoints(points);
        rules.enrolledCompetitor(competitionId, competitorId);

        Instant now = Instant.now(clock);
        if (!competition.isActiveAt(now)) {
            throw ValidationException.competitionNotActive();
        }

        ScoringHistoryEntry saved = scoringHistoryRepository.save(ScoringHistoryEntry.builder()
            .competitionId(competitionId)
            .competitorId(competitorId)
            .scoringCriterionId(criterionId)
            .scoringCriterionName(criterion.getName())
            .pointsGiven(points)
            .createdAt(Timestamp.from(now))
            .addedByUserId(userId)
            .build());
        holds.holdIfChecked(competitionId, competitorId, criterionId, userId, now);
        return new Recorded(saved, competition, criterion);
    }
}
