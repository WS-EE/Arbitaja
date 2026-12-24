package com.arbitaja.backend.scoring.core.application.agent;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.check.AgentAssignment;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckScript;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckTargets;
import com.arbitaja.backend.scoring.core.domain.model.check.CompetitorVariables;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.domain.model.check.TargetHost;
import com.arbitaja.backend.scoring.core.domain.model.check.Transport;
import com.arbitaja.backend.scoring.core.port.in.agent.AgentRequest;
import com.arbitaja.backend.scoring.core.port.in.agent.GetAgentAssignmentUseCase;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Builds an agent's assignment (spec 0023): only its own checks, only checks whose criterion is still linked
 * and not manual, and per competitor only the targets their variables fill. No names or emails.
 */
@Service
@RequiredArgsConstructor
public class GetAgentAssignmentService implements GetAgentAssignmentUseCase {

    private final AgentRequests agentRequests;
    private final CheckSetupRepositoryPort setup;
    private final ScoreRecordingRules rules;

    @Override
    @Transactional
    public AgentAssignment assignment(@NonNull AgentRequest request) {
        agentRequests.authorize(request);
        AgentRequests.Authorized authorized = agentRequests.lockAssignment(request);
        ScoringAgent agent = authorized.agent();
        ScoringCompetition competition = authorized.competition();
        Integer competitionId = competition.getId();

        Map<Integer, TargetHost> hosts = setup.findHosts(competitionId).stream()
            .collect(Collectors.toMap(TargetHost::getId, Function.identity()));
        Map<Integer, CheckScript> scripts = setup.findScripts(competitionId).stream()
            .collect(Collectors.toMap(CheckScript::getId, Function.identity()));
        List<CompetitorVariables> competitors = setup.findVariables(competitionId);

        List<AgentAssignment.Check> checks = new ArrayList<>();
        Set<Integer> usedScripts = new LinkedHashSet<>();
        for (ScoringCheck check : setup.findChecks(competitionId)) {
            TargetHost host = check.getTargetHostId() == null ? null : hosts.get(check.getTargetHostId());
            boolean needsHost = check.getTransport() == Transport.SSH || check.getTargetHostId() != null;
            if ((needsHost && host == null) || rules.checkableCriterion(competitionId, check.getCriterionId()).isEmpty()) {
                continue;
            }
            // Only the competitors this agent runs the check for: the check's agent, else theirs, else the default.
            List<CompetitorVariables> mine = competitors.stream()
                .filter(competitor -> check.runBy(agent.getId(), competitor.agentId(), authorized.defaultAgentId()))
                .toList();
            if (mine.isEmpty() && !agent.getId().equals(check.getAgentId())) {
                continue;
            }
            List<AgentAssignment.Target> targets = mine.stream()
                .map(competitor -> CheckTargets.fill(check, host, competitor))
                .flatMap(Optional::stream)
                .toList();
            checks.add(new AgentAssignment.Check(check.getId(), check.getCriterionId(), check.getScriptId(),
                host == null ? null : host.getName(), check.getTransport().value(), check.getMatchRule().value(), check.getTimeoutSeconds(),
                check.getArgs(), targets));
            usedScripts.add(check.getScriptId());
        }
        List<AgentAssignment.Script> scriptList = usedScripts.stream()
            .map(scripts::get)
            .map(script -> new AgentAssignment.Script(script.getId(), script.getName(),
                script.getInterpreter().value(), script.getBody(), script.getSha256()))
            .toList();

        Instant now = authorized.now();
        AgentAssignment.Competition state = new AgentAssignment.Competition(competitionId,
            competition.getStartTime() == null ? null : competition.getStartTime().toInstant(),
            competition.getEndTime() == null ? null : competition.getEndTime().toInstant(),
            competition.getAgentScoringClosedAt(), competition.isScorePublished(),
            competition.isAgentScoringOpenAt(now) && !competition.isArchived());
        AgentAssignment.Agent agentView = new AgentAssignment.Agent(agent.getId(), agent.getName(),
            agent.getRoundIntervalSeconds(), agent.getConcurrency());

        String revision = revisionOf(state, agentView, scriptList, checks);
        return new AgentAssignment(revision, now, state, agentView, scriptList, checks);
    }

    /** A hash of everything but the server time, so an unchanged assignment keeps its revision. */
    static String revisionOf(AgentAssignment.Competition state, AgentAssignment.Agent agent,
                             List<AgentAssignment.Script> scripts, List<AgentAssignment.Check> checks) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            // Records print their components in order, and maps here keep a fixed (sorted) order.
            String text = state + "\n" + agent + "\n" + scripts + "\n" + checks;
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
