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
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Handles an agent's outcomes (spec 0023). Each outcome is judged on its own: a refused one doesn't stop the
 * rest of the batch. An accepted outcome replaces the latest run of its check and competitor, unless it is a
 * replay or older than the stored run; it records a score only when it judged the work (pass or fail), agent
 * scores record now (agent scoring open, scores not published), no judge holds the criterion, and the points
 * differ from the current score.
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

    @Override
    @Transactional
    public List<Result> report(@NonNull AgentRequest request, @NonNull List<ReportedOutcome> outcomes) {
        if (outcomes.size() > MAX_BATCH) {
            throw new ValidationException("outcomes: at most " + MAX_BATCH + " in one request");
        }
        AgentRequests.Authorized authorized = agentRequests.authorize(request);
        List<Result> results = new ArrayList<>(outcomes.size());
        for (ReportedOutcome outcome : outcomes) {
            results.add(handle(authorized, outcome));
        }
        return results;
    }

    private Result handle(AgentRequests.Authorized authorized, ReportedOutcome reported) {
        ScoringCompetition competition = authorized.competition();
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
        Optional<ScoringCheck> found = setup.findCheck(competitionId, reported.checkId());
        if (found.isEmpty()) {
            return refused(reported, "Check " + reported.checkId() + " is not in this competition");
        }
        ScoringCheck check = found.get();
        Integer competitorAgentId = setup.findCompetitorAgentId(competitionId, reported.competitorId()).orElse(null);
        if (!check.runBy(agent.getId(), competitorAgentId, authorized.defaultAgentId())) {
            return refused(reported, "Check " + check.getId() + " runs on another agent for competitor "
                + reported.competitorId());
        }
        Optional<ScoringCriterion> criterion = rules.checkableCriterion(competitionId, check.getCriterionId());
        if (criterion.isEmpty()) {
            return refused(reported, "The criterion of check " + check.getId()
                + " is no longer linked to the competition, or is manual");
        }
        if (!rules.isEnrolled(competitionId, reported.competitorId())) {
            return refused(reported, "Competitor " + reported.competitorId() + " is not in this competition");
        }
        if (competition.isArchived()) {
            return refused(reported, "The competition is archived");
        }
        if (!competition.hasStartedAt(now)) {
            return refused(reported, "The competition hasn't started yet");
        }
        if (competition.getAgentScoringClosedAt() != null) {
            return refused(reported, "Agent scoring is closed");
        }

        if (runs.existsRunId(reported.runId())) {
            return new Result(reported.runId(), Status.UNCHANGED, "This run was reported already");
        }
        Optional<CheckRun> stored = runs.find(check.getId(), reported.competitorId());
        if (stored.isPresent() && stored.get().getStartedAt() != null
            && reported.startedAt().isBefore(stored.get().getStartedAt())) {
            return new Result(reported.runId(), Status.UNCHANGED, "A newer run is stored already");
        }

        Double points = outcome.points(criterion.get().getTotalPoints());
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

        if (points == null) {
            return new Result(reported.runId(), Status.UNCHANGED, "An error outcome doesn't change the score");
        }
        if (!competition.agentScoresRecordAt(now)) {
            return new Result(reported.runId(), Status.UNCHANGED,
                "The scores are published: the run is stored but records no score");
        }
        Optional<ScoreHold> hold = holds.findOpen(competitionId, reported.competitorId(), check.getCriterionId());
        if (hold.isPresent()) {
            String by = hold.get().getHeldByUsername();
            return new Result(reported.runId(), Status.HELD, by == null ? "Held by a judge" : "Held by " + by);
        }
        return agentScores.recordIfChanged(competitionId, reported.competitorId(), criterion.get(), check, points,
                agent.getUserId(), run.getStdout(), now)
            .map(entry -> new Result(reported.runId(), Status.RECORDED, null))
            .orElseGet(() -> new Result(reported.runId(), Status.UNCHANGED, null));
    }

    private static Result refused(ReportedOutcome reported, String message) {
        return new Result(reported.runId(), Status.REFUSED, message);
    }
}
