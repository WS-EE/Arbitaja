package com.arbitaja.backend.competition.adapter.in.web.competition;

import com.arbitaja.backend.competition.adapter.in.web.competition.dto.request.CompetitionUpsertRequest;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.request.OverwriteCompetitionCompetitorsRequest;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.response.CompetitionResponse;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.response.DeletedCompetitionResponse;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.response.GeneralMessageResponse;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.response.ScoresOutsideTimesResponse;
import com.arbitaja.backend.competition.adapter.in.web.annotations.RequiresCompetitionPermission;
import com.arbitaja.backend.competition.adapter.util.CompetitionWebMapper;
import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.ScoresOutsideTimes;
import com.arbitaja.backend.competition.core.port.in.competition.GetCompetitionUseCase;
import com.arbitaja.backend.competition.core.port.in.competition.ManageCompetitionUseCase;
import com.arbitaja.backend.competition.core.port.in.security.CheckCompetitionPermissionUseCase;
import com.arbitaja.backend.common.PagedResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

/**
 * Inbound REST adapter for competition management use cases.
 */
@RestController
@RequestMapping("/v2/competition")
@RequiredArgsConstructor
@Log4j2
public class CompetitionControllerV2 {

    private final GetCompetitionUseCase getCompetitionUseCase;
    private final ManageCompetitionUseCase manageCompetitionUseCase;
    private final CompetitionWebMapper mapper;
    private final CheckCompetitionPermissionUseCase checkPermissionUseCase;

    @GetMapping
    public ResponseEntity<PagedResponse<CompetitionResponse>> getAllCompetitions(
        @RequestParam(required = false, defaultValue = "") String search,
        @RequestParam(required = false, defaultValue = "") String status,
        @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        log.info("Getting competitions paged, search={}, status={}", search, status);
        CompetitionWebMapper.Viewer viewer = viewer();
        return ResponseEntity.ok(PagedResponse.from(
            getCompetitionUseCase.getCompetitionsPaged(search, status, pageable)
                .map(competition -> mapper.toResponse(competition, viewer))
        ));
    }

    @GetMapping("/{id}")
    public ResponseEntity<CompetitionResponse> getCompetitionById(@PathVariable Integer id) {
        log.info("Getting competition by id: {}", id);
        return ResponseEntity.ok(mapper.toResponse(getCompetitionUseCase.getCompetitionById(id), viewer()));
    }

    @GetMapping("/competitor/{competitorId}")
    @RequiresCompetitionPermission(CompetitionPermissionCode.VIEW_COMPETITIONS)
    @Operation(summary = "Get competitions of a competitor",
        description = "Returns every competition the competitor takes part in, newest first.")
    public ResponseEntity<List<CompetitionResponse>> getCompetitionsByCompetitorId(@PathVariable Integer competitorId) {
        log.info("Getting competitions for competitor id: {}", competitorId);
        return ResponseEntity.ok(getCompetitionUseCase.getCompetitionsByCompetitorId(competitorId).stream()
            .map(competition -> mapper.toResponse(competition, viewer()))
            .toList());
    }

    @GetMapping("/by-name")
    @RequiresCompetitionPermission(CompetitionPermissionCode.VIEW_COMPETITIONS)
    public ResponseEntity<CompetitionResponse> getCompetitionByName(@RequestParam String name) {
        log.info("Getting competition by name: {}", name);
        return ResponseEntity.ok(mapper.toResponse(getCompetitionUseCase.getCompetitionByName(name), viewer()));
    }

    @PostMapping
    @RequiresCompetitionPermission(CompetitionPermissionCode.MANAGE_COMPETITIONS)
    public ResponseEntity<CompetitionResponse> createCompetition(@RequestBody @Valid CompetitionUpsertRequest request) {
        log.info("Creating competition: {}", request.name());
        return ResponseEntity.status(201).body(
            mapper.toResponse(manageCompetitionUseCase.createCompetition(mapper.toCommand(request)), viewer())
        );
    }

    @PutMapping("/{id}")
    @RequiresCompetitionPermission(value = CompetitionPermissionCode.MANAGE_COMPETITIONS, competitionParam = "id")
    @Operation(summary = "Update a competition",
        description = "Valid times are always accepted. The response also counts the recorded scores that now "
            + "fall outside the times: scores_before_start still count but aren't drawn on the chart, "
            + "scores_after_end stop counting.")
    public ResponseEntity<CompetitionResponse> updateCompetition(
        @PathVariable Integer id,
        @RequestBody @Valid CompetitionUpsertRequest request
    ) {
        log.info("Updating competition id: {}", id);
        Competition saved = manageCompetitionUseCase.updateCompetition(id, mapper.toCommand(request));
        ScoresOutsideTimes outside = getCompetitionUseCase.getScoresOutsideTimes(id, saved.getStartTime().toInstant(),
            saved.getEndTime().toInstant());
        return ResponseEntity.ok(mapper.toResponse(saved, viewer(), outside));
    }

    @GetMapping("/{id}/scores-outside")
    @RequiresCompetitionPermission(value = CompetitionPermissionCode.MANAGE_COMPETITIONS, competitionParam = "id")
    @Operation(summary = "Count scores outside new times",
        description = "How many recorded scores of the competition would fall before start_time (with the "
            + "earliest) and after end_time (with the latest). Read-only: the admin form asks before saving "
            + "times that leave scores outside.")
    public ResponseEntity<ScoresOutsideTimesResponse> getScoresOutsideTimes(
        @PathVariable Integer id,
        @RequestParam("start_time") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startTime,
        @RequestParam("end_time") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endTime
    ) {
        return ResponseEntity.ok(mapper.toResponse(getCompetitionUseCase.getScoresOutsideTimes(id, startTime, endTime)));
    }

    @PostMapping("/{competitionId}/competitors/{competitorId}")
    @RequiresCompetitionPermission(value = CompetitionPermissionCode.MANAGE_COMPETITIONS, competitionParam = "competitionId")
    public ResponseEntity<CompetitionResponse> addCompetitorToCompetition(
        @PathVariable Integer competitionId,
        @PathVariable Integer competitorId
    ) {
        log.info("Adding competitor {} to competition {}", competitorId, competitionId);
        return ResponseEntity.ok(
            mapper.toResponse(manageCompetitionUseCase.addCompetitorToCompetition(competitionId, competitorId), viewer())
        );
    }

    @DeleteMapping("/{competitionId}/competitors/{competitorId}")
    @RequiresCompetitionPermission(value = CompetitionPermissionCode.MANAGE_COMPETITIONS, competitionParam = "competitionId")
    public ResponseEntity<CompetitionResponse> removeCompetitorFromCompetition(
        @PathVariable Integer competitionId,
        @PathVariable Integer competitorId
    ) {
        log.info("Removing competitor {} from competition {}", competitorId, competitionId);
        return ResponseEntity.ok(
            mapper.toResponse(manageCompetitionUseCase.removeCompetitorFromCompetition(competitionId, competitorId), viewer())
        );
    }

    @PutMapping("/{competitionId}/competitors")
    @RequiresCompetitionPermission(value = CompetitionPermissionCode.MANAGE_COMPETITIONS, competitionParam = "competitionId")
    public ResponseEntity<CompetitionResponse> overwriteCompetitionCompetitors(
        @PathVariable Integer competitionId,
        @RequestBody OverwriteCompetitionCompetitorsRequest request
    ) {
        log.info("Overwriting competitors {} for competition {}", request.competitorIds(), competitionId);
        return ResponseEntity.ok(
            mapper.toResponse(manageCompetitionUseCase.overwriteCompetitionCompetitors(competitionId, request.competitorIds()), viewer())
        );
    }

    @DeleteMapping("/{id}")
    @RequiresCompetitionPermission(CompetitionPermissionCode.MANAGE_COMPETITIONS)
    @Operation(summary = "Delete a competition",
        description = "Without scores it is removed at once. With scores it must be archived, needs "
            + "DELETE_SCORING_RESULTS and the exact competition_name. It stays available for restoration until the purge.")
    public ResponseEntity<GeneralMessageResponse> deleteCompetition(
        @PathVariable Integer id,
        @RequestParam(name = "competition_name", required = false) String competitionName
    ) {
        log.info("Deleting competition id: {}", id);
        manageCompetitionUseCase.deleteCompetition(id, competitionName, currentUsername());
        return ResponseEntity.ok(new GeneralMessageResponse("Competition deleted successfully"));
    }

    @PostMapping("/{id}/archive")
    @RequiresCompetitionPermission(value = CompetitionPermissionCode.ARCHIVE_COMPETITIONS, competitionParam = "id")
    @Operation(summary = "Archive a competition",
        description = "Makes an ended competition with published scores read-only.")
    public ResponseEntity<CompetitionResponse> archiveCompetition(@PathVariable Integer id) {
        log.info("Archiving competition id: {}", id);
        return ResponseEntity.ok(mapper.toResponse(manageCompetitionUseCase.archiveCompetition(id, currentUsername()),
            viewer()));
    }

    @PostMapping("/{id}/unarchive")
    @RequiresCompetitionPermission(CompetitionPermissionCode.UNARCHIVE_COMPETITIONS)
    @Operation(summary = "Unarchive a competition", description = "Makes an archived competition changeable again.")
    public ResponseEntity<CompetitionResponse> unarchiveCompetition(@PathVariable Integer id) {
        log.info("Unarchiving competition id: {}", id);
        return ResponseEntity.ok(mapper.toResponse(manageCompetitionUseCase.unarchiveCompetition(id), viewer()));
    }

    @GetMapping("/deleted")
    @RequiresCompetitionPermission(CompetitionPermissionCode.RESTORE_COMPETITIONS)
    @Operation(summary = "List deleted competitions",
        description = "Deleted competitions, newest deletion first, with their score counts and purge dates.")
    public ResponseEntity<PagedResponse<DeletedCompetitionResponse>> getDeletedCompetitions(
        @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(PagedResponse.from(
            getCompetitionUseCase.getDeletedCompetitions(pageable).map(mapper::toDeletedResponse)));
    }

    @PostMapping("/{id}/restore")
    @RequiresCompetitionPermission(CompetitionPermissionCode.RESTORE_COMPETITIONS)
    @Operation(summary = "Restore a deleted competition", description = "Brings it back archived, with everything it had.")
    public ResponseEntity<CompetitionResponse> restoreCompetition(@PathVariable Integer id) {
        log.info("Restoring competition id: {}", id);
        return ResponseEntity.ok(mapper.toResponse(manageCompetitionUseCase.restoreCompetition(id), viewer()));
    }

    private static String currentUsername() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    /** What the caller may see of the competition's people; anonymous callers get the public view. */
    private CompetitionWebMapper.Viewer viewer() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            return CompetitionWebMapper.Viewer.PUBLIC;
        }
        return new CompetitionWebMapper.Viewer(
            holds(auth.getName(), CompetitionPermissionCode.VIEW_COMPETITORS),
            holds(auth.getName(), CompetitionPermissionCode.VIEW_USERS));
    }

    private boolean holds(String username, CompetitionPermissionCode key) {
        return checkPermissionUseCase.assertUserHasPermissions(username, new CompetitionPermissionCode[]{key}, null);
    }
}
