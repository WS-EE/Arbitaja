package com.arbitaja.backend.scoring.core.application.agent;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import com.arbitaja.backend.scoring.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.port.in.agent.AgentRequest;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.security.ScoringPermissionGatewayPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * The checks every agent request passes before anything else (spec 0023): the key's user is an agent of the
 * key's competition, the agent is enabled, the call comes from an allowed address, and the agent's user holds
 * RECORD_SCORING_RESULTS in the competition (CheckAccess). Any failure refuses the whole request with 403;
 * the key itself was checked by {@code ApiKeyAuthenticationFilter} (401).
 */
@Component
@RequiredArgsConstructor
public class AgentRequests {

    private final CheckSetupRepositoryPort setup;
    private final ScoreRecordingRules rules;
    private final ScoringPermissionGatewayPort permissionGateway;
    private final Clock clock;

    /** The authorized agent, its competition, the competition's default agent and the time the request is handled. */
    public record Authorized(ScoringAgent agent, ScoringCompetition competition, Integer defaultAgentId, Instant now) {
    }

    /** Refuse an invalid caller before taking any score locks. Do not lock the agent row here. */
    public void authorize(@NonNull AgentRequest request) {
        ScoringAgent agent = setup.findAgentByUser(request.userId())
            .filter(found -> found.getCompetitionId().equals(request.competitionId()))
            .orElseThrow(ForbiddenException::notAnAgent);
        checkAgent(agent, request);
        if (!permissionGateway.userHasPermissions(request.username(),
            new ScoringPermissionCode[]{ScoringPermissionCode.RECORD_SCORING_RESULTS}, request.competitionId())) {
            throw ForbiddenException.cannotRecordIn(request.competitionId());
        }
    }

    /**
     * After authorization and any score locks, keep this competition's routing stable until commit.
     * An administrator may have disabled or reassigned the agent while a report waited. Update last
     * seen only now, so a waiting report never holds an agent row that the administrator needs.
     */
    public Authorized lockAssignment(@NonNull AgentRequest request) {
        ScoringCompetition competition = rules.competitionForScoring(request.competitionId());
        List<ScoringAgent> agents = setup.findAgents(request.competitionId());
        ScoringAgent agent = agents.stream().filter(found -> request.userId().equals(found.getUserId()))
            .findFirst().orElseThrow(ForbiddenException::notAnAgent);
        checkAgent(agent, request);
        Instant now = Instant.now(clock);
        setup.touchAgent(agent.getId(), now, request.agentVersion());
        return new Authorized(agent, competition, defaultAgentOf(agents), now);
    }

    private static void checkAgent(ScoringAgent agent, AgentRequest request) {
        if (!agent.isEnabled()) {
            throw ForbiddenException.agentDisabled(agent.getName());
        }
        if (!agent.allowsAddress(request.clientAddress())) {
            throw ForbiddenException.addressNotAllowed(agent.getName(), request.clientAddress());
        }
    }

    /**
     * The agent marked default; else the first agent that isn't built-in (never after the 0030 migration). The
     * built-in agent is the default only when someone made it so: never by falling back (decisions/0038.*).
     */
    public static Integer defaultAgentOf(List<ScoringAgent> agents) {
        return agents.stream().filter(ScoringAgent::isDefaultAgent).map(ScoringAgent::getId).findFirst()
            .orElseGet(() -> agents.stream().filter(agent -> !agent.isBuiltin()).map(ScoringAgent::getId)
                .min(Comparator.naturalOrder()).orElse(null));
    }
}
