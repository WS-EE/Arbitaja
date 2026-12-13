package com.arbitaja.backend.competition.adapter.in.web.competitor;

import com.arbitaja.backend.competition.adapter.in.web.competitor.dto.request.LinkCompetitorUserRequest;
import com.arbitaja.backend.competition.adapter.in.web.competitor.dto.response.CompetitorUserLinkPreviewResponse;
import com.arbitaja.backend.competition.adapter.in.web.competitor.dto.response.PossibleUserResponse;
import io.swagger.v3.oas.annotations.Parameter;
import java.util.List;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.response.GeneralMessageResponse;
import com.arbitaja.backend.competition.adapter.in.web.competitor.dto.request.CompetitorUpsertRequest;
import com.arbitaja.backend.competition.adapter.in.web.competitor.dto.response.CompetitorResponse;
import com.arbitaja.backend.competition.adapter.in.web.annotations.RequiresCompetitionPermission;
import com.arbitaja.backend.competition.adapter.util.CompetitorWebMapper;
import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import com.arbitaja.backend.competition.core.port.in.competitor.GetCompetitorUseCase;
import com.arbitaja.backend.competition.core.port.in.competitor.ManageCompetitorUseCase;
import com.arbitaja.backend.common.PagedResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Inbound REST adapter for competitor create/edit operations.
 */
@RestController
@RequestMapping("/v2/competitor")
@RequiredArgsConstructor
@Log4j2
public class CompetitorControllerV2 {

    private final ManageCompetitorUseCase manageCompetitorUseCase;
    private final GetCompetitorUseCase getCompetitorUseCase;
    private final CompetitorWebMapper mapper;

    @PostMapping
    @RequiresCompetitionPermission(CompetitionPermissionCode.MANAGE_COMPETITORS)
    public ResponseEntity<CompetitorResponse> createCompetitor(@RequestBody @Valid CompetitorUpsertRequest request) {
        log.info("Creating competitor: {}", request.alias());
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(mapper.toResponse(manageCompetitorUseCase.createCompetitor(mapper.toCommand(request))));
    }

    @PutMapping("/{id}")
    @RequiresCompetitionPermission(CompetitionPermissionCode.MANAGE_COMPETITORS)
    public ResponseEntity<CompetitorResponse> editCompetitor(
        @PathVariable Integer id,
        @RequestBody @Valid CompetitorUpsertRequest request
    ) {
        log.info("Editing competitor id: {}", id);
        return ResponseEntity.ok(mapper.toResponse(manageCompetitorUseCase.updateCompetitor(id, mapper.toCommand(request))));
    }

    @GetMapping("/{id}")
    @RequiresCompetitionPermission(CompetitionPermissionCode.VIEW_COMPETITORS)
    public ResponseEntity<CompetitorResponse> getCompetitor(@PathVariable Integer id) {
        log.info("Getting competitor id: {}", id);
        return ResponseEntity.ok(mapper.toResponse(getCompetitorUseCase.getCompetitorById(id)));
    }

    @GetMapping
    @RequiresCompetitionPermission(CompetitionPermissionCode.VIEW_COMPETITORS)
    public ResponseEntity<PagedResponse<CompetitorResponse>> getAllCompetitors(
        @RequestParam(required = false, defaultValue = "") String search,
        @Parameter(description = "Only competitors linked to this user (spec 0034)")
        @RequestParam(name = "user_id", required = false) Integer userId,
        @PageableDefault(size = 20, sort = "alias", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        log.info("Getting competitors paged, search={}", search);
        return ResponseEntity.ok(PagedResponse.from(
            getCompetitorUseCase.getCompetitorsPaged(search, userId, pageable)
                .map(mapper::toResponse)
        ));
    }

    @GetMapping("/competition/{competitionId}")
    @RequiresCompetitionPermission(CompetitionPermissionCode.VIEW_COMPETITORS)
    public ResponseEntity<Set<CompetitorResponse>> getCompetitorsByCompetitionId(@PathVariable Integer competitionId) {
        log.info("Getting competitors for competition id: {}", competitionId);
        return ResponseEntity.ok(
            getCompetitorUseCase.getCompetitorsByCompetitionId(competitionId).stream()
                .map(mapper::toResponse)
                .collect(Collectors.toSet()));
    }

    @PutMapping("/{id}/user")
    @RequiresCompetitionPermission(CompetitionPermissionCode.MANAGE_COMPETITORS)
    @Operation(summary = "Link a competitor to a user",
        description = "Spec 0034. Every published competition the competitor is in keeps the competitor's own name, "
            + "email and school where they differ from the user's; elsewhere the user's data shows. Needs ASSIGN_ROLES "
            + "and every permission the user holds (403 otherwise); 409 if it is linked to another user.")
    public ResponseEntity<CompetitorResponse> linkUser(@PathVariable Integer id,
                                                       @RequestBody @Valid LinkCompetitorUserRequest request) {
        log.info("Linking competitor id: {} to user id: {}", id, request.userId());
        return ResponseEntity.ok(mapper.toResponse(manageCompetitorUseCase.linkToUser(id, request.userId())));
    }

    @DeleteMapping("/{id}/user")
    @RequiresCompetitionPermission(CompetitionPermissionCode.MANAGE_COMPETITORS)
    @Operation(summary = "Unlink a competitor from its user",
        description = "Spec 0034. Removes the kept data: every competition shows the competitor's own data again. "
            + "The same permissions as linking; 409 if it isn't linked.")
    public ResponseEntity<CompetitorResponse> unlinkUser(@PathVariable Integer id) {
        log.info("Unlinking competitor id: {}", id);
        return ResponseEntity.ok(mapper.toResponse(manageCompetitorUseCase.unlinkFromUser(id)));
    }

    @GetMapping("/{id}/user-link-preview")
    @RequiresCompetitionPermission(CompetitionPermissionCode.MANAGE_COMPETITORS)
    @Operation(summary = "Preview linking a competitor to a user",
        description = "Spec 0034. The fields that differ and the published competitions that will keep the "
            + "competitor's data. The same permissions as linking; changes nothing.")
    public ResponseEntity<CompetitorUserLinkPreviewResponse> previewUserLink(
        @PathVariable Integer id,
        @RequestParam(name = "user_id") Integer userId
    ) {
        return ResponseEntity.ok(mapper.toResponse(manageCompetitorUseCase.previewLink(id, userId)));
    }

    @GetMapping("/possible-users")
    @RequiresCompetitionPermission({CompetitionPermissionCode.MANAGE_COMPETITORS, CompetitionPermissionCode.VIEW_USERS})
    @Operation(summary = "Users who may be a competitor",
        description = "Spec 0034: users with this email (trimmed, case ignored) or this full name, for the competitor "
            + "form's Possible user hint.")
    public ResponseEntity<List<PossibleUserResponse>> possibleUsers(
        @RequestParam(required = false) String email,
        @RequestParam(name = "full_name", required = false) String fullName
    ) {
        return ResponseEntity.ok(getCompetitorUseCase.findPossibleUsers(email, fullName).stream()
            .map(mapper::toResponse)
            .toList());
    }

    @DeleteMapping("/{id}")
    @RequiresCompetitionPermission(CompetitionPermissionCode.MANAGE_COMPETITORS)
    @Operation(summary = "Delete competitor",
        description = "Deletes a competitor and its competition memberships. Returns 409 if scores have been recorded for the competitor.")
    public ResponseEntity<GeneralMessageResponse> deleteCompetitor(@PathVariable Integer id) {
        log.info("Deleting competitor id: {}", id);
        manageCompetitorUseCase.deleteCompetitor(id);
        return ResponseEntity.ok(new GeneralMessageResponse("Competitor deleted successfully"));
    }
}
