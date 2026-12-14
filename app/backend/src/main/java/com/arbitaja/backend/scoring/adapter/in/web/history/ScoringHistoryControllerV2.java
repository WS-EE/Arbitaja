package com.arbitaja.backend.scoring.adapter.in.web.history;

import com.arbitaja.backend.scoring.adapter.in.web.history.dto.request.AddScoringHistoryRequest;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoringHistoryEntryResponse;
import com.arbitaja.backend.scoring.adapter.util.ScoringHistoryWebMapper;
import com.arbitaja.backend.scoring.core.port.in.history.RecordScoringHistoryUseCase;
import com.arbitaja.backend.common.security.ApiKeyAuthenticationToken;
import com.arbitaja.backend.scoring.core.domain.exception.AuthenticationRequiredException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inbound REST adapter for recording scoring history entries.
 */
@RestController
@RequestMapping("/v2/scoring/history")
@RequiredArgsConstructor
@Log4j2
public class ScoringHistoryControllerV2 {

    private final RecordScoringHistoryUseCase recordScoringHistoryUseCase;
    private final ScoringHistoryWebMapper mapper;

    @PostMapping
    @Operation(summary = "Record a scoring result",
        description = "Records a new scoring history entry for a competitor, as the user of the personal API key. "
            + "401 without a valid key; 403 when the key's user lacks RECORD_SCORING_RESULTS in the competition or "
            + "the key is limited to another competition; 409 when the competition is archived or its scores are "
            + "published.")
    @Parameters({
        @Parameter(name = "X-API-KEY", description = "Your personal API key (arb_...)", required = true, in = ParameterIn.HEADER)
    })
    public ResponseEntity<ScoringHistoryEntryResponse> recordScore(
            @RequestBody @Valid AddScoringHistoryRequest request,
            Authentication authentication) {
        // The security chain only lets this request through with a valid personal key.
        if (!(authentication instanceof ApiKeyAuthenticationToken key)) {
            throw new AuthenticationRequiredException();
        }
        log.info("Recording score for competition={} competitor={} criterion={} points={}",
            request.competitionId(), request.competitorId(), request.criteriaId(), request.points());
        return ResponseEntity.status(201).body(
            mapper.toResponse(recordScoringHistoryUseCase.recordScore(
                mapper.toCommand(request, key.getUserId(), key.getName(), key.getCompetitionLimit())))
        );
    }
}
