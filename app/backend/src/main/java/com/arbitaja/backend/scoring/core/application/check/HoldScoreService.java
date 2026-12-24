package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.application.history.ScoringAuditDetails;
import com.arbitaja.backend.scoring.core.application.history.ScoringUsers;
import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.model.Reason;
import com.arbitaja.backend.scoring.core.domain.model.ScoreHold;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckRun;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.port.in.check.HoldScoreUseCase;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckRunRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreHoldRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Set points and Release to agent (spec 0023, decisions/0026.*). Both need agent scoring open: from the start
 * time until it is closed, also after the end time, and never while the scores are published or archived
 * (409). The controller checks RECORD_SCORING_RESULTS in the competition.
 */
@Service
@RequiredArgsConstructor
public class HoldScoreService implements HoldScoreUseCase {

    private final ScoreRecordingRules rules;
    private final CheckSetupRepositoryPort setup;
    private final CheckRunRepositoryPort runs;
    private final ScoreHoldRepositoryPort holds;
    private final ScoreLockPort scoreLocks;
    private final ScoringHistoryRepositoryPort history;
    private final AgentScores agentScores;
    private final ScoringUserLookupPort userLookup;
    private final ScoringAuditPort audit;
    private final Clock clock;

    @Override
    @Transactional
    public HeldScore setPoints(@NonNull Integer competitionId, @NonNull Integer competitorId, @NonNull Integer criterionId,
                               @NonNull Double points, UUID runId, String reason, @NonNull String username) {
        Integer userId = ScoringUsers.idOf(userLookup, username);
        scoreLocks.lock(competitionId, competitorId, criterionId);
        ScoringCompetition competition = rules.competitionForScoring(competitionId);
        Instant now = Instant.now(clock);
        competition.assertAgentScoringOpen(now);
        String why = Reason.of(reason);
        ScoreRecordingRules.PersonScore score = rules.personScore(competitionId, competitorId, criterionId, points,
            userId, now, why);
        ScoringCriterion criterion = score.criterion();
        ScoringCheck check = checkOf(competitionId, criterionId);
        // The judge decided from the run on screen: keep its output, unless a newer run has replaced it (spec 0035).
        CheckRun shown = null;
        if (runId != null) {
            shown = runs.find(check.getId(), competitorId)
                .filter(latest -> runId.equals(latest.getRunId()))
                .orElseThrow(StateConflictException::newerRun);
        }

        ScoringHistoryEntry row = score.row();
        ScoringHistoryEntry entry = history.save(shown == null ? row : row.withRunOutput(shown));
        boolean opened = holds.holdIfNotHeld(competitionId, competitorId, criterionId, userId, now);
        ScoreHold hold = holds.findOpen(competitionId, competitorId, criterionId).orElseThrow();

        Map<String, Object> details = details(competition, competitorId, criterion);
        details.put("score_id", entry.getId());
        details.put("points", points);
        details.put("run_id", runId == null ? null : runId.toString());
        details.put("reason", why);
        audit.record(opened ? ScoringAuditAction.SCORE_HELD : ScoringAuditAction.SCORE_ADDED_IN_APP,
            competitionId, details);
        return new HeldScore(hold, entry);
    }

    @Override
    @Transactional
    public ScoringHistoryEntry release(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                       @NonNull Integer criterionId, @NonNull String username) {
        Integer userId = ScoringUsers.idOf(userLookup, username);
        scoreLocks.lock(competitionId, competitorId, criterionId);
        ScoringCompetition competition = rules.competitionForScoring(competitionId);
        Instant now = Instant.now(clock);
        competition.assertAgentScoringOpen(now);
        ScoringCriterion criterion = rules.linkedCriterion(competitionId, criterionId);
        ScoringCheck check = checkOf(competitionId, criterionId);
        ScoreHold hold = holds.findOpen(competitionId, competitorId, criterionId)
            .orElseThrow(() -> EntityNotFoundException.noHold(competitorId, criterionId));
        holds.release(hold.getId(), userId, now);

        // The latest run's points count at once, so the score doesn't wait for the next round.
        ScoringHistoryEntry recorded = null;
        Optional<CheckRun> latest = runs.find(check.getId(), competitorId);
        if (latest.isPresent() && latest.get().getPoints() != null && !criterion.isManualOnly()) {
            Optional<Integer> agentUser = Optional.ofNullable(latest.get().getAgentId())
                .flatMap(agentId -> setup.findAgent(competitionId, agentId))
                .map(ScoringAgent::getUserId);
            if (agentUser.isPresent()) {
                // The latest run can predate a decrease in the maximum.
                criterion.checkPoints(latest.get().getPoints());
                recorded = agentScores.recordIfChanged(competitionId, competitorId, criterion, check,
                    latest.get().getPoints(), agentUser.get(), latest.get(), now).orElse(null);
            }
        }

        Map<String, Object> details = details(competition, competitorId, criterion);
        details.put("held_by", hold.getHeldByUsername());
        details.put("recorded_points", recorded == null ? null : recorded.getPointsGiven());
        audit.record(ScoringAuditAction.SCORE_RELEASED, competitionId, details);
        return recorded;
    }

    private ScoringCheck checkOf(Integer competitionId, Integer criterionId) {
        return setup.findCheckOfCriterion(competitionId, criterionId)
            .orElseThrow(() -> EntityNotFoundException.noCheck(competitionId, criterionId));
    }

    private static Map<String, Object> details(ScoringCompetition competition, Integer competitorId,
                                               ScoringCriterion criterion) {
        return ScoringAuditDetails.ofScore(competition, competitorId, criterion.getId(), criterion.getName());
    }
}
