package com.arbitaja.backend.scoring.core.application.agent;

import com.arbitaja.backend.scoring.core.application.check.AgentScores;
import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.ScoreHold;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckRun;
import com.arbitaja.backend.scoring.core.domain.model.check.Outcome;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.port.in.agent.AgentRequest;
import com.arbitaja.backend.scoring.core.port.in.agent.ReportCheckOutcomesUseCase;
import com.arbitaja.backend.scoring.core.port.out.check.CheckRunRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreHoldRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Handles an agent's outcomes (spec 0023). Each outcome is judged on its own: a refused one doesn't stop the
 * rest of the batch. An accepted outcome replaces the latest run of its check and competitor, unless it is a
 * replay or older than the stored run; it records a score only when it judged the work (pass or fail), agent
 * scores record now (agent scoring open, scores not published), no judge holds the criterion, and the points
 * differ from the current score.
 *
 * <p>Everything an outcome is checked against is loaded once per batch, one query each (spec 0032), and kept
 * up to date as the batch stores runs and records scores, so the results are the same as one outcome at a
 * time. Only the writes run per outcome.</p>
 *
 * <p>Before it reads the holds and current scores, the batch locks every competitor and criterion it names,
 * in one statement (spec 0040). A person's score takes the same lock before it is saved, so whichever
 * commits second sees the first: an outcome never overwrites a judge's score recorded at the same moment.</p>
 */
@Service
@RequiredArgsConstructor
public class ReportCheckOutcomesService implements ReportCheckOutcomesUseCase {

    private final AgentRequests agentRequests;
    private final CheckSetupRepositoryPort setup;
    private final CheckRunRepositoryPort runs;
    private final ScoreHoldRepositoryPort holds;
    private final ScoreRecordingRules rules;
    private final AgentScores agentScores;
    private final ScoringHistoryRepositoryPort history;
    private final ScoreLockPort scoreLocks;

    @Override
    @Transactional
    public List<Result> report(@NonNull AgentRequest request, @NonNull List<ReportedOutcome> outcomes) {
        if (outcomes.size() > MAX_BATCH) {
            throw new ValidationException("outcomes: at most " + MAX_BATCH + " in one request");
        }
        AgentRequests.Authorized authorized = agentRequests.authorize(request);
        Batch batch = load(authorized, outcomes);
        List<Result> results = new ArrayList<>(outcomes.size());
        for (ReportedOutcome outcome : outcomes) {
            results.add(handle(authorized, batch, outcome));
        }
        return results;
    }

    /** What the batch is checked against, by key; runs and scores are updated as the batch goes. */
    private record Batch(ScoringCompetition competition,
                         Map<Integer, ScoringCheck> checks,
                         Map<Integer, Integer> competitorAgents,
                         Map<Integer, ScoringCriterion> criteria,
                         Set<UUID> storedRunIds,
                         Map<List<Integer>, Instant> runStarts,
                         Map<List<Integer>, ScoreHold> openHolds,
                         Map<List<Integer>, Double> currentPoints) {
    }

    private Batch load(AgentRequests.Authorized authorized, List<ReportedOutcome> outcomes) {
        Integer competitionId = authorized.competition().getId();
        Map<Integer, ScoringCheck> checks = new HashMap<>();
        setup.findChecks(competitionId).forEach(check -> checks.put(check.getId(), check));
        Map<Integer, Integer> competitorAgents = new HashMap<>();
        setup.findMemberships(competitionId)
            .forEach(membership -> competitorAgents.put(membership.competitorId(), membership.agentId()));
        // The holds and current scores are read only after the locks, so a person's score that was being
        // recorded is committed and seen (spec 0040).
        scoreLocks.lockAll(competitionId, outcomes.stream()
            .filter(outcome -> outcome.competitorId() != null && checks.containsKey(outcome.checkId()))
            .map(outcome -> new ScoreLockPort.ScoreKey(outcome.competitorId(),
                checks.get(outcome.checkId()).getCriterionId()))
            .toList());
        // Publication or closure may have completed while this batch waited for a score.
        ScoringCompetition competition = rules.competitionForScoring(competitionId);
        Set<UUID> runIds = outcomes.stream().map(ReportedOutcome::runId).filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Map<List<Integer>, Instant> runStarts = new HashMap<>();
        runs.findRunStarts(competitionId)
            .forEach(start -> runStarts.put(List.of(start.checkId(), start.competitorId()), start.startedAt()));
        Map<List<Integer>, ScoreHold> openHolds = new HashMap<>();
        holds.findOpenInCompetition(competitionId)
            .forEach(hold -> openHolds.put(List.of(hold.getCompetitorId(), hold.getCriterionId()), hold));
        Map<List<Integer>, Double> currentPoints = new HashMap<>();
        history.findCurrentInCompetition(competitionId).forEach(entry -> currentPoints.put(
            List.of(entry.getCompetitorId(), entry.getScoringCriterionId()), entry.getPointsGiven()));
        return new Batch(competition, checks, competitorAgents,
            rules.checkableCriteria(competitionId), new HashSet<>(runs.findExistingRunIds(runIds)), runStarts,
            openHolds, currentPoints);
    }

    private Result handle(AgentRequests.Authorized authorized, Batch batch, ReportedOutcome reported) {
        ScoringCompetition competition = batch.competition();
        ScoringAgent agent = authorized.agent();
        Instant now = authorized.now();
        Integer competitionId = competition.getId();

        Outcome outcome;
        try {
            outcome = Outcome.of(reported.outcome());
        } catch (ValidationException e) {
            return refused(reported, e.getMessage());
        }
        if (reported.runId() == null || reported.checkId() == null || reported.competitorId() == null
            || reported.startedAt() == null) {
            return refused(reported, "run_id, check_id, competitor_id and started_at are required");
        }
        ScoringCheck check = batch.checks().get(reported.checkId());
        if (check == null) {
            return refused(reported, "Check " + reported.checkId() + " is not in this competition");
        }
        Integer competitorAgentId = batch.competitorAgents().get(reported.competitorId());
        if (!check.runBy(agent.getId(), competitorAgentId, authorized.defaultAgentId())) {
            return refused(reported, "Check " + check.getId() + " runs on another agent for competitor "
                + reported.competitorId());
        }
        ScoringCriterion criterion = batch.criteria().get(check.getCriterionId());
        if (criterion == null) {
            return refused(reported, "The criterion of check " + check.getId()
                + " is no longer linked to the competition, or is manual");
        }
        if (!batch.competitorAgents().containsKey(reported.competitorId())) {
            return refused(reported, "Competitor " + reported.competitorId() + " is not in this competition");
        }
        Optional<ScoringCompetition.AgentScoringRefusal> refusal = competition.agentScoringRefusal(now);
        if (refusal.isPresent()) {
            return refused(reported, refusal.get().message());
        }

        if (batch.storedRunIds().contains(reported.runId())) {
            return new Result(reported.runId(), Status.UNCHANGED, "This run was reported already");
        }
        List<Integer> runKey = List.of(check.getId(), reported.competitorId());
        Instant storedStart = batch.runStarts().get(runKey);
        if (storedStart != null && reported.startedAt().isBefore(storedStart)) {
            return new Result(reported.runId(), Status.UNCHANGED, "A newer run is stored already");
        }

        Double points = outcome.points(criterion.getTotalPoints());
        CheckRun run = CheckRun.builder()
            .checkId(check.getId())
            .criterionId(check.getCriterionId())
            .competitorId(reported.competitorId())
            .agentId(agent.getId())
            .runId(reported.runId())
            .outcome(outcome)
            .points(points)
            .stdout(CheckRun.cut(reported.stdout()))
            .stderr(CheckRun.cut(reported.stderr()))
            .startedAt(reported.startedAt())
            .receivedAt(now)
            .durationMs(reported.durationMs())
            .build();
        runs.saveLatest(run);
        batch.storedRunIds().add(reported.runId());
        batch.runStarts().put(runKey, reported.startedAt());

        if (points == null) {
            return new Result(reported.runId(), Status.UNCHANGED, "An error outcome doesn't change the score");
        }
        if (!competition.agentScoresRecordAt(now)) {
            return new Result(reported.runId(), Status.UNCHANGED,
                "The scores are published: the run is stored but records no score");
        }
        List<Integer> scoreKey = List.of(reported.competitorId(), check.getCriterionId());
        ScoreHold hold = batch.openHolds().get(scoreKey);
        if (hold != null) {
            String by = hold.getHeldByUsername();
            return new Result(reported.runId(), Status.HELD, by == null ? "Held by a judge" : "Held by " + by);
        }
        return agentScores.recordIfChanged(competitionId, reported.competitorId(), criterion, check, points,
                agent.getUserId(), run, now, batch.currentPoints().get(scoreKey))
            .map(entry -> {
                batch.currentPoints().put(scoreKey, entry.getPointsGiven());
                return new Result(reported.runId(), Status.RECORDED, null);
            })
            .orElseGet(() -> new Result(reported.runId(), Status.UNCHANGED, null));
    }

    private static Result refused(ReportedOutcome reported, String message) {
        return new Result(reported.runId(), Status.REFUSED, message);
    }
}
