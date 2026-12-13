package com.arbitaja.backend.scoring.adapter.in.web.agent;

import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.request.CompetitorAgentRequest;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.request.ScoringAgentRequest;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response.NewAgentKeyResponse;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response.RegisteredAgentResponse;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response.ScoringAgentResponse;
import com.arbitaja.backend.scoring.adapter.in.web.annotations.RequiresScoringPermission;
import com.arbitaja.backend.scoring.adapter.in.web.shared.dto.response.GeneralMessageResponse;
import com.arbitaja.backend.scoring.adapter.util.ScoringCheckWebMapper;
import com.arbitaja.backend.scoring.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.scoring.core.port.in.agent.CloseAgentScoringUseCase;
import com.arbitaja.backend.scoring.core.port.in.agent.ManageScoringAgentsUseCase;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.MANAGE_SCORING_AGENTS;
import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.VIEW_SCORING_CHECKS;

/**
 * A competition's scoring agents and closing agent scoring (spec 0023). Session endpoints; every key is
 * checked in the competition in the path.
 */
@RestController
@RequestMapping("/v2/scoring/competition/{competitionId}")
@RequiredArgsConstructor
public class ScoringAgentControllerV2 {

    private final ManageScoringAgentsUseCase agents;
    private final CloseAgentScoringUseCase closing;
    private final ScoringCheckWebMapper mapper;

    @GetMapping("/agents")
    @RequiresScoringPermission(value = VIEW_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "List the competition's scoring agents", description = "With their keys, without secrets.")
    public ResponseEntity<List<ScoringAgentResponse>> list(@PathVariable Integer competitionId) {
        return ResponseEntity.ok(agents.listAgents(competitionId).stream()
            .map(view -> mapper.toResponse(view.agent(), view.keys(), view.competitorIds()))
            .toList());
    }

    @PostMapping(value = "/agents", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Register a scoring agent",
        description = "Creates the agent's script account (agent-<competition id>-<name>), its scorer role in the "
            + "competition and an agent key, which is shown this once. The key expires 7 days after the end time, "
            + "within the maximum key lifetime.")
    public ResponseEntity<RegisteredAgentResponse> register(@PathVariable Integer competitionId,
                                                            @RequestBody @Valid ScoringAgentRequest request) {
        ManageScoringAgentsUseCase.RegisteredAgent registered = agents.registerAgent(competitionId, command(request));
        return ResponseEntity.status(201).body(new RegisteredAgentResponse(
            mapper.toResponse(registered.agent(), List.of(new ManageScoringAgentsUseCase.KeyInfo(
                registered.key().keyId(), registered.key().keyPrefix(), registered.agent().getCreatedAt(),
                registered.key().expiresAt(), null, null)), registered.competitorIds()),
            mapper.toResponse(registered.key())));
    }

    @PutMapping(value = "/agents/{agentId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Change a scoring agent",
        description = "Omitted fields keep their value. A new name renames the agent's account too "
            + "(agent-<competition id>-<name>); its key keeps working. Disabling stops it at once. competitor_ids, "
            + "when given, replaces the competitors whose default agent it is.")
    public ResponseEntity<ScoringAgentResponse> update(@PathVariable Integer competitionId, @PathVariable Integer agentId,
                                                       @RequestBody @Valid ScoringAgentRequest request) {
        ManageScoringAgentsUseCase.AgentView view = agents.updateAgent(competitionId, agentId, command(request));
        return ResponseEntity.ok(mapper.toResponse(view.agent(), view.keys(), view.competitorIds()));
    }

    @PutMapping("/agents/{agentId}/default")
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Make a scoring agent the competition's default",
        description = "The default agent runs the checks set to the competition's default agent, and the checks set "
            + "to the competitor's default agent for competitors without one.")
    public ResponseEntity<GeneralMessageResponse> makeDefault(@PathVariable Integer competitionId,
                                                              @PathVariable Integer agentId) {
        agents.makeDefault(competitionId, agentId);
        return ResponseEntity.ok(new GeneralMessageResponse("Default agent changed"));
    }

    @PostMapping("/agents/{agentId}/key")
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Renew a scoring agent's key",
        description = "A new key, shown this once. The older keys stop working once the agent uses the new one.")
    public ResponseEntity<NewAgentKeyResponse> renewKey(@PathVariable Integer competitionId,
                                                        @PathVariable Integer agentId) {
        return ResponseEntity.status(201).body(mapper.toResponse(agents.renewKey(competitionId, agentId)));
    }

    @DeleteMapping("/agents/{agentId}")
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Delete a scoring agent",
        description = "Removes the agent with its account and keys. 409 while it runs checks or once it recorded "
            + "scores: disable it instead.")
    public ResponseEntity<GeneralMessageResponse> delete(@PathVariable Integer competitionId,
                                                         @PathVariable Integer agentId) {
        agents.deleteAgent(competitionId, agentId);
        return ResponseEntity.ok(new GeneralMessageResponse("Scoring agent deleted"));
    }

    @PutMapping("/competitor-agents/{competitorId}")
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Set a competitor's own agent",
        description = "The agent runs the competitor's checks that name no agent; a check that names an agent "
            + "still runs there. agent_id null returns the competitor to the default agent (the first one registered).")
    public ResponseEntity<GeneralMessageResponse> setCompetitorAgent(@PathVariable Integer competitionId,
                                                                     @PathVariable Integer competitorId,
                                                                     @RequestBody CompetitorAgentRequest request) {
        agents.setCompetitorAgent(competitionId, competitorId, request.agentId());
        return ResponseEntity.ok(new GeneralMessageResponse("Competitor's agent saved"));
    }

    @PostMapping("/agent-scoring/close")
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Close agent scoring",
        description = "At the end time or later: agents stop at their next poll, their outcomes are refused, and "
            + "setting points and releasing get 409. Can be reopened.")
    public ResponseEntity<GeneralMessageResponse> close(@PathVariable Integer competitionId) {
        closing.close(competitionId, username());
        return ResponseEntity.ok(new GeneralMessageResponse("Agent scoring closed"));
    }

    @PostMapping("/agent-scoring/reopen")
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Reopen agent scoring")
    public ResponseEntity<GeneralMessageResponse> reopen(@PathVariable Integer competitionId) {
        closing.reopen(competitionId);
        return ResponseEntity.ok(new GeneralMessageResponse("Agent scoring reopened"));
    }

    private static ManageScoringAgentsUseCase.AgentCommand command(ScoringAgentRequest request) {
        return ManageScoringAgentsUseCase.AgentCommand.builder()
            .name(request.name())
            .enabled(request.enabled())
            .allowedAddresses(request.allowedAddresses())
            .roundIntervalSeconds(request.roundIntervalSeconds())
            .concurrency(request.concurrency())
            .competitorIds(request.competitorIds())
            .build();
    }

    private static String username() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            throw new AuthenticationRequiredException();
        }
        return auth.getName();
    }
}
