package com.arbitaja.backend.scoring.adapter.util;

import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response.AgentAssignmentResponse;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response.AgentKeyResponse;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response.NewAgentKeyResponse;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response.OutcomeResultsResponse;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response.ScoringAgentResponse;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.CheckRunsResponse;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.CheckScriptResponse;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.CompetitorVariablesResponse;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.ScoringCheckResponse;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.TargetHostResponse;
import com.arbitaja.backend.scoring.core.domain.model.check.AgentAssignment;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckScript;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.domain.model.check.TargetHost;
import com.arbitaja.backend.scoring.core.port.in.agent.ManageScoringAgentsUseCase;
import com.arbitaja.backend.scoring.core.port.in.agent.ReportCheckOutcomesUseCase;
import com.arbitaja.backend.scoring.core.port.in.check.GetCheckRunsUseCase;
import com.arbitaja.backend.scoring.core.port.in.check.ManageScoringChecksUseCase;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Domain ↔ DTO for the checks and agents of spec 0023.
 */
@Component
public class ScoringCheckWebMapper {

    public TargetHostResponse toResponse(TargetHost host) {
        return new TargetHostResponse(host.getId(), host.getName(), host.getAddress(), host.getJumpAddress());
    }

    public CheckScriptResponse toResponse(CheckScript script) {
        return new CheckScriptResponse(script.getId(), script.getName(), script.getInterpreter().value(),
            script.getBody(), script.getSha256());
    }

    public ScoringCheckResponse toResponse(ScoringCheck check) {
        return new ScoringCheckResponse(check.getId(), check.getCriterionId(), check.getAgentMode().value(),
            check.getAgentId(), check.getScriptId(),
            check.getTargetHostId(), check.getTransport().value(), check.getMatchRule().value(),
            check.getExpectedOutput(), check.getTimeoutSeconds(), check.getArgs());
    }

    public CompetitorVariablesResponse toResponse(ManageScoringChecksUseCase.VariablesRow row) {
        return new CompetitorVariablesResponse(row.variables().competitorId(), row.variables().displayName(),
            row.variables().values(), row.unfilled(), row.variables().agentId());
    }

    public ScoringAgentResponse toResponse(ScoringAgent agent, List<ManageScoringAgentsUseCase.KeyInfo> keys,
                                           List<Integer> competitorIds) {
        return new ScoringAgentResponse(agent.getId(), agent.getName(), agent.getUsername(), agent.isEnabled(),
            agent.getAllowedAddresses(), agent.getRoundIntervalSeconds(), agent.getConcurrency(), agent.getLastSeenAt(),
            agent.getAgentVersion(), agent.getCreatedAt(),
            keys.stream().map(key -> new AgentKeyResponse(key.keyId(), key.keyPrefix(), key.createdAt(),
                key.expiresAt(), key.lastUsedAt(), key.revokedAt())).toList(),
            agent.isDefaultAgent(), competitorIds, agent.isBuiltin());
    }

    public NewAgentKeyResponse toResponse(ManageScoringAgentsUseCase.NewKey key) {
        return new NewAgentKeyResponse(key.keyId(), key.keyPrefix(), key.secret(), key.expiresAt());
    }

    public OutcomeResultsResponse toResponse(List<ReportCheckOutcomesUseCase.Result> results) {
        return new OutcomeResultsResponse(results.stream()
            .map(result -> new OutcomeResultsResponse.OutcomeResult(result.runId(),
                result.status().name().toLowerCase(Locale.ROOT), result.message()))
            .toList());
    }

    public CheckRunsResponse toResponse(GetCheckRunsUseCase.CheckRunsStatus status) {
        return new CheckRunsResponse(
            status.agentScoringClosedAt(),
            status.agentScoresRecord(),
            status.runs().stream().map(run -> new CheckRunsResponse.CheckRunEntry(run.getCheckId(),
                run.getCriterionId(), run.getCompetitorId(), run.getAgentId(), run.getRunId(), run.getOutcome().value(),
                run.getPoints(), run.getStdout(), run.getStderr(), run.getStartedAt(), run.getReceivedAt(),
                run.getDurationMs())).toList(),
            status.holds().stream().map(hold -> new CheckRunsResponse.ScoreHoldEntry(hold.getCompetitorId(),
                hold.getCriterionId(), hold.getHeldByUsername(), hold.getHeldAt())).toList(),
            status.unfilled().stream().map(unfilled -> new CheckRunsResponse.UnfilledTarget(unfilled.checkId(),
                unfilled.competitorId(), unfilled.missingVariables())).toList(),
            status.agents().stream().map(agent -> new CheckRunsResponse.AgentStatus(agent.getId(), agent.getName(),
                agent.isEnabled(), agent.getLastSeenAt(), agent.getAgentVersion())).toList(),
            status.scores() == null ? null : status.scores().stream().map(score -> new CheckRunsResponse.RecordedScore(
                score.getCompetitorId(), score.getScoringCriterionId(), score.getPointsGiven(),
                score.getAddedByUsername(), score.getId(), score.getCreatedAt().toInstant())).toList());
    }

    public AgentAssignmentResponse toResponse(AgentAssignment assignment) {
        AgentAssignment.Competition competition = assignment.competition();
        AgentAssignment.Agent agent = assignment.agent();
        return new AgentAssignmentResponse(
            assignment.revision(),
            assignment.serverTime(),
            new AgentAssignmentResponse.AssignmentCompetition(competition.id(), competition.startTime(),
                competition.endTime(), competition.agentScoringClosedAt(), competition.scoresPublished(),
                competition.scoringOpen()),
            new AgentAssignmentResponse.AssignmentAgent(agent.id(), agent.name(), agent.roundIntervalSeconds(),
                agent.concurrency()),
            assignment.scripts().stream().map(script -> new AgentAssignmentResponse.AssignmentScript(script.id(),
                script.name(), script.interpreter(), script.body(), script.sha256())).toList(),
            assignment.checks().stream().map(check -> new AgentAssignmentResponse.AssignmentCheck(check.id(),
                check.criterionId(), check.scriptId(), check.targetHostName(), check.transport(), check.matchRule(),
                check.timeoutSeconds(), check.args(),
                check.targets().stream().map(target -> new AgentAssignmentResponse.AssignmentTarget(
                    target.competitorId(), target.variables(), target.targetAddress(), target.jumpAddress(),
                    target.expectedOutput(), target.pattern())).toList())).toList());
    }
}
