package com.arbitaja.backend.scoring.adapter.in.web.check;

import com.arbitaja.backend.scoring.adapter.in.web.annotations.RequiresScoringPermission;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.request.CheckScriptRequest;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.request.CompetitorVariablesRequest;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.request.ScoringCheckRequest;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.request.TargetHostRequest;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.CheckScriptResponse;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.CompetitorVariablesResponse;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.ScoringCheckResponse;
import com.arbitaja.backend.scoring.adapter.in.web.check.dto.response.TargetHostResponse;
import com.arbitaja.backend.scoring.adapter.in.web.shared.dto.response.GeneralMessageResponse;
import com.arbitaja.backend.scoring.adapter.util.ScoringCheckWebMapper;
import com.arbitaja.backend.scoring.core.port.in.check.ManageScoringChecksUseCase;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.MANAGE_SCORING_CHECKS;
import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.VIEW_SCORING_CHECKS;

/**
 * Setting up a competition's checks (spec 0023): target hosts, scripts, checks and competitor variables.
 * Reading needs VIEW_SCORING_CHECKS, changing MANAGE_SCORING_CHECKS, both in the competition in the path;
 * whoever can change them can run commands on the agent host and on competitors' machines.
 */
@RestController
@RequestMapping("/v2/scoring/competition/{competitionId}")
@RequiredArgsConstructor
public class ScoringCheckSetupControllerV2 {

    private final ManageScoringChecksUseCase checks;
    private final ScoringCheckWebMapper mapper;

    // Target hosts

    @GetMapping("/target-hosts")
    @RequiresScoringPermission(value = VIEW_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "List the competition's target hosts")
    public ResponseEntity<List<TargetHostResponse>> listHosts(@PathVariable Integer competitionId) {
        return ResponseEntity.ok(checks.listHosts(competitionId).stream().map(mapper::toResponse).toList());
    }

    @PostMapping(value = "/target-hosts", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "Create a target host",
        description = "An address and an optional jump host address, both with placeholders such as {{team}}.")
    public ResponseEntity<TargetHostResponse> createHost(@PathVariable Integer competitionId,
                                                         @RequestBody @Valid TargetHostRequest request) {
        return ResponseEntity.status(201).body(mapper.toResponse(checks.createHost(competitionId, host(request))));
    }

    @PutMapping(value = "/target-hosts/{hostId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "Change a target host")
    public ResponseEntity<TargetHostResponse> updateHost(@PathVariable Integer competitionId, @PathVariable Integer hostId,
                                                         @RequestBody @Valid TargetHostRequest request) {
        return ResponseEntity.ok(mapper.toResponse(checks.updateHost(competitionId, hostId, host(request))));
    }

    @DeleteMapping("/target-hosts/{hostId}")
    @RequiresScoringPermission(value = MANAGE_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "Delete a target host", description = "409 while a check or a recorded score refers to it.")
    public ResponseEntity<GeneralMessageResponse> deleteHost(@PathVariable Integer competitionId,
                                                             @PathVariable Integer hostId) {
        checks.deleteHost(competitionId, hostId);
        return ResponseEntity.ok(new GeneralMessageResponse("Target host deleted"));
    }

    // Scripts

    @GetMapping("/scripts")
    @RequiresScoringPermission(value = VIEW_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "List the competition's scripts")
    public ResponseEntity<List<CheckScriptResponse>> listScripts(@PathVariable Integer competitionId) {
        return ResponseEntity.ok(checks.listScripts(competitionId).stream().map(mapper::toResponse).toList());
    }

    @PostMapping(value = "/scripts", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "Create a script", description = "The audit log keeps its SHA-256.")
    public ResponseEntity<CheckScriptResponse> createScript(@PathVariable Integer competitionId,
                                                            @RequestBody @Valid CheckScriptRequest request) {
        return ResponseEntity.status(201).body(mapper.toResponse(checks.createScript(competitionId, script(request))));
    }

    @PutMapping(value = "/scripts/{scriptId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "Change a script", description = "Agents pick up the change at their next poll.")
    public ResponseEntity<CheckScriptResponse> updateScript(@PathVariable Integer competitionId,
                                                            @PathVariable Integer scriptId,
                                                            @RequestBody @Valid CheckScriptRequest request) {
        return ResponseEntity.ok(mapper.toResponse(checks.updateScript(competitionId, scriptId, script(request))));
    }

    @DeleteMapping("/scripts/{scriptId}")
    @RequiresScoringPermission(value = MANAGE_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "Delete a script", description = "409 while a check uses it.")
    public ResponseEntity<GeneralMessageResponse> deleteScript(@PathVariable Integer competitionId,
                                                               @PathVariable Integer scriptId) {
        checks.deleteScript(competitionId, scriptId);
        return ResponseEntity.ok(new GeneralMessageResponse("Script deleted"));
    }

    // Checks

    @GetMapping("/checks")
    @RequiresScoringPermission(value = VIEW_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "List the competition's checks")
    public ResponseEntity<List<ScoringCheckResponse>> listChecks(@PathVariable Integer competitionId) {
        return ResponseEntity.ok(checks.listChecks(competitionId).stream().map(mapper::toResponse).toList());
    }

    @PostMapping(value = "/checks", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "Create a check",
        description = "One per criterion, for a criterion linked to the competition and not manual. A regex or "
            + "wildcard that RE2 can't compile gets 400.")
    public ResponseEntity<ScoringCheckResponse> createCheck(@PathVariable Integer competitionId,
                                                            @RequestBody @Valid ScoringCheckRequest request) {
        return ResponseEntity.status(201).body(mapper.toResponse(checks.createCheck(competitionId, check(request))));
    }

    @PutMapping(value = "/checks/{checkId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "Change a check", description = "Its criterion can't change.")
    public ResponseEntity<ScoringCheckResponse> updateCheck(@PathVariable Integer competitionId,
                                                            @PathVariable Integer checkId,
                                                            @RequestBody @Valid ScoringCheckRequest request) {
        return ResponseEntity.ok(mapper.toResponse(checks.updateCheck(competitionId, checkId, check(request))));
    }

    @DeleteMapping("/checks/{checkId}")
    @RequiresScoringPermission(value = MANAGE_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "Delete a check", description = "Removes it with its runs. 409 once it recorded scores.")
    public ResponseEntity<GeneralMessageResponse> deleteCheck(@PathVariable Integer competitionId,
                                                              @PathVariable Integer checkId) {
        checks.deleteCheck(competitionId, checkId);
        return ResponseEntity.ok(new GeneralMessageResponse("Check deleted"));
    }

    // Competitor variables

    @GetMapping("/competitor-variables")
    @RequiresScoringPermission(value = VIEW_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "List competitors' variables",
        description = "Every enrolled competitor, with their variables and the target hosts and checks they can't fill.")
    public ResponseEntity<List<CompetitorVariablesResponse>> listVariables(@PathVariable Integer competitionId) {
        return ResponseEntity.ok(checks.listVariables(competitionId).stream().map(mapper::toResponse).toList());
    }

    @PutMapping(value = "/competitor-variables/{competitorId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_CHECKS, competitionParam = "competitionId")
    @Operation(summary = "Set a competitor's variables",
        description = "Replaces them: a flat object of strings and numbers, names [a-z][a-z0-9_]*.")
    public ResponseEntity<CompetitorVariablesResponse> setVariables(@PathVariable Integer competitionId,
                                                                    @PathVariable Integer competitorId,
                                                                    @RequestBody @Valid CompetitorVariablesRequest request) {
        var saved = checks.setVariables(competitionId, competitorId, request.variables());
        return ResponseEntity.ok(new CompetitorVariablesResponse(saved.competitorId(), saved.displayName(),
            saved.values(), List.of(), saved.agentId()));
    }

    private static ManageScoringChecksUseCase.HostCommand host(TargetHostRequest request) {
        return ManageScoringChecksUseCase.HostCommand.builder()
            .name(request.name())
            .address(request.address())
            .jumpAddress(request.jumpAddress())
            .build();
    }

    private static ManageScoringChecksUseCase.ScriptCommand script(CheckScriptRequest request) {
        return ManageScoringChecksUseCase.ScriptCommand.builder()
            .name(request.name())
            .interpreter(request.interpreter())
            .body(request.body())
            .build();
    }

    private static ManageScoringChecksUseCase.CheckCommand check(ScoringCheckRequest request) {
        return ManageScoringChecksUseCase.CheckCommand.builder()
            .criterionId(request.criterionId())
            .agentMode(request.agentMode())
            .agentId(request.agentId())
            .scriptId(request.scriptId())
            .targetHostId(request.targetHostId())
            .transport(request.transport())
            .matchRule(request.matchRule())
            .expectedOutput(request.expectedOutput())
            .timeoutSeconds(request.timeoutSeconds())
            .args(request.args())
            .build();
    }
}
