package com.arbitaja.backend.scoring.adapter.in.web.agent;

import com.arbitaja.backend.common.security.ApiKeyAuthenticationToken;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.request.CheckOutcomeRequest;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.request.ReportOutcomesRequest;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response.AgentAssignmentResponse;
import com.arbitaja.backend.scoring.adapter.in.web.agent.dto.response.OutcomeResultsResponse;
import com.arbitaja.backend.scoring.adapter.util.ScoringCheckWebMapper;
import com.arbitaja.backend.scoring.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.scoring.core.domain.model.check.AgentAssignment;
import com.arbitaja.backend.scoring.core.port.in.agent.AgentRequest;
import com.arbitaja.backend.scoring.core.port.in.agent.GetAgentAssignmentUseCase;
import com.arbitaja.backend.scoring.core.port.in.agent.ReportCheckOutcomesUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The agent API (spec 0023, {@code docs/app/scoring-agents.md}, a public contract). Only agent keys reach it:
 * {@code ApiKeyAuthenticationFilter} answers 401 for a missing, unknown, revoked or expired key and for a
 * personal key. The services answer 403 for a disabled agent, an address it doesn't allow, or a user without
 * RECORD_SCORING_RESULTS in the competition.
 */
@RestController
@RequestMapping("/v2/scoring/agent")
@RequiredArgsConstructor
public class AgentApiControllerV2 {

    private final GetAgentAssignmentUseCase getAssignment;
    private final ReportCheckOutcomesUseCase reportOutcomes;
    private final ScoringCheckWebMapper mapper;

    @Parameters({
        @Parameter(name = "X-API-KEY", description = "The agent key (arb_...)", required = true, in = ParameterIn.HEADER)
    })
    @GetMapping("/assignment")
    @Operation(summary = "Fetch the agent's assignment",
        description = "The competition's times and state, the server time, the agent's checks with their scripts, "
            + "and per competitor the filled-in addresses and expected outputs. Send the last revision in "
            + "If-None-Match to get 304 while nothing changed.")
    public ResponseEntity<AgentAssignmentResponse> assignment(
            Authentication authentication, HttpServletRequest request,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        AgentAssignment assignment = getAssignment.assignment(agentRequest(authentication, request));
        String etag = "\"" + assignment.revision() + "\"";
        if (ifNoneMatch != null && (ifNoneMatch.equals(etag) || ifNoneMatch.equals(assignment.revision()))) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).build();
        }
        return ResponseEntity.ok().eTag(etag).body(mapper.toResponse(assignment));
    }

    @Parameters({
        @Parameter(name = "X-API-KEY", description = "The agent key (arb_...)", required = true, in = ParameterIn.HEADER)
    })
    @PostMapping(value = "/outcomes", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Report check outcomes",
        description = "At most 100 outcomes. Each gets its own status: recorded, unchanged, held or refused (with a "
            + "message); a refused outcome doesn't stop the rest of the batch.")
    public ResponseEntity<OutcomeResultsResponse> outcomes(Authentication authentication, HttpServletRequest request,
                                                           @RequestBody @Valid ReportOutcomesRequest body) {
        List<ReportCheckOutcomesUseCase.ReportedOutcome> outcomes = body.outcomes().stream()
            .map(AgentApiControllerV2::toOutcome)
            .toList();
        return ResponseEntity.ok(mapper.toResponse(reportOutcomes.report(agentRequest(authentication, request), outcomes)));
    }

    private static ReportCheckOutcomesUseCase.ReportedOutcome toOutcome(CheckOutcomeRequest outcome) {
        return ReportCheckOutcomesUseCase.ReportedOutcome.builder()
            .runId(outcome.runId())
            .checkId(outcome.checkId())
            .competitorId(outcome.competitorId())
            .startedAt(outcome.startedAt())
            .durationMs(outcome.durationMs())
            .outcome(outcome.outcome())
            .stdout(outcome.stdout())
            .stderr(outcome.stderr())
            .build();
    }

    private static AgentRequest agentRequest(Authentication authentication, HttpServletRequest request) {
        // The security chain only lets an agent key through; an agent key always has a competition.
        if (!(authentication instanceof ApiKeyAuthenticationToken key)
            || !ApiKeyAuthenticationToken.KIND_AGENT.equals(key.getKind()) || key.getCompetitionLimit() == null) {
            throw new AuthenticationRequiredException();
        }
        String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        String version = userAgent == null ? null : userAgent.substring(0, Math.min(userAgent.length(), 100));
        return new AgentRequest(key.getUserId(), key.getName(), key.getCompetitionLimit(), request.getRemoteAddr(),
            version);
    }
}
