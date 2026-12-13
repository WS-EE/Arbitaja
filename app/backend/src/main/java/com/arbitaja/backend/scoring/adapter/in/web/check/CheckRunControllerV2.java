package com.arbitaja.backend.scoring.adapter.in.web.check;

import com.arbitaja.backend.scoring.adapter.in.web.annotations.RequiresScoringPermission;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.request.SetPointsRequest;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.CheckRunsResponse;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.HeldScoreResponse;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.ReleasedScoreResponse;
import com.arbitaja.backend.scoring.adapter.util.ScoringCheckWebMapper;
import com.arbitaja.backend.scoring.adapter.util.ScoringHistoryWebMapper;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import com.arbitaja.backend.scoring.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.in.check.GetCheckRunsUseCase;
import com.arbitaja.backend.scoring.core.port.in.check.HoldScoreUseCase;
import com.arbitaja.backend.scoring.core.port.in.security.CheckScoringPermissionUseCase;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.RECORD_SCORING_RESULTS;
import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.VIEW_SCORING_CHECKS;

/**
 * The Checks tab (spec 0023): the latest runs, and Set points and Release to agent, which record points with
 * a login session. They take only JSON and rely on the SameSite=Lax session cookie against other sites.
 */
@RestController
@RequestMapping("/v2/scoring/competition/{competitionId}")
@RequiredArgsConstructor
public class CheckRunControllerV2 {

    private final GetCheckRunsUseCase checkRuns;
    private final HoldScoreUseCase holds;
    private final ScoringCheckWebMapper mapper;
    private final ScoringHistoryWebMapper historyMapper;
    private final CheckScoringPermissionUseCase permissions;

    @GetMapping("/check-runs")
    @RequiresScoringPermission(value = VIEW_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "The latest run of each check per competitor",
        description = "With the open holds, the targets competitors' variables can't fill, and the agents' last poll. "
            + "Run output is untrusted: show it as plain text.")
    public ResponseEntity<CheckRunsResponse> status(@PathVariable Integer competitionId) {
        return ResponseEntity.ok(mapper.toResponse(checkRuns.status(competitionId, viewerSeesHistory(competitionId))));
    }

    @PutMapping(value = "/competitor/{competitorId}/criteria/{criterionId}/hold",
        consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = RECORD_SCORING_RESULTS, competitionParam = "competitionId")
    @Operation(summary = "Set points for a checked criterion",
        description = "Records the points as the logged-in user and holds the criterion for the competitor, so the "
            + "agent's outcomes record nothing there until released. From the start time until agent scoring is "
            + "closed; 409 once closed or while the scores are published.")
    public ResponseEntity<HeldScoreResponse> setPoints(@PathVariable Integer competitionId,
                                                       @PathVariable Integer competitorId,
                                                       @PathVariable Integer criterionId,
                                                       @RequestBody @Valid SetPointsRequest request) {
        HoldScoreUseCase.HeldScore held = holds.setPoints(competitionId, competitorId, criterionId, request.points(),
            request.runId(), request.reason(), username());
        return ResponseEntity.ok(new HeldScoreResponse(historyMapper.toResponse(held.entry()),
            held.hold().getHeldByUsername(), held.hold().getHeldAt()));
    }

    @DeleteMapping("/competitor/{competitorId}/criteria/{criterionId}/hold")
    @RequiresScoringPermission(value = RECORD_SCORING_RESULTS, competitionParam = "competitionId")
    @Operation(summary = "Release a checked criterion to the agent",
        description = "Ends the hold. When the latest run's points differ from the current score they are recorded "
            + "at once, as the agent. 404 when nothing is held; 409 once closed or while the scores are published.")
    public ResponseEntity<ReleasedScoreResponse> release(@PathVariable Integer competitionId,
                                                         @PathVariable Integer competitorId,
                                                         @PathVariable Integer criterionId) {
        ScoringHistoryEntry recorded = holds.release(competitionId, competitorId, criterionId, username());
        return ResponseEntity.ok(new ReleasedScoreResponse(true,
            recorded == null ? null : historyMapper.toResponse(recorded)));
    }

    /** The current scores go only to viewers who see them in the Score history tab anyway (spec 0035). */
    private boolean viewerSeesHistory(Integer competitionId) {
        return permissions.assertUserHasPermissions(username(),
            new ScoringPermissionCode[]{ScoringPermissionCode.VIEW_SCORING_HISTORY}, competitionId);
    }

    private static String username() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            throw new AuthenticationRequiredException();
        }
        return auth.getName();
    }
}
