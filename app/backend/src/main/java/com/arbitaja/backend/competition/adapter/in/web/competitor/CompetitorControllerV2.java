package com.arbitaja.backend.competition.adapter.in.web.competitor;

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
    @RequiresCompetitionPermission(CompetitionPermissionCode.CREATE_UPDATE_COMPETITORS)
    public ResponseEntity<CompetitorResponse> createCompetitor(@RequestBody @Valid CompetitorUpsertRequest request) {
        log.info("Creating competitor: {}", request.alias());
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(mapper.toResponse(manageCompetitorUseCase.createCompetitor(mapper.toCommand(request))));
    }

    @PutMapping("/{id}")
    @RequiresCompetitionPermission(CompetitionPermissionCode.CREATE_UPDATE_COMPETITORS)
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
        @PageableDefault(size = 20, sort = "alias", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        log.info("Getting competitors paged, search={}", search);
        return ResponseEntity.ok(PagedResponse.from(
            getCompetitorUseCase.getCompetitorsPaged(search, pageable)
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

    @DeleteMapping("/{id}")
    @RequiresCompetitionPermission(CompetitionPermissionCode.CREATE_UPDATE_COMPETITORS)
    @Operation(summary = "Delete competitor",
        description = "Deletes a competitor and its competition memberships. Returns 409 if scores have been recorded for the competitor.")
    public ResponseEntity<GeneralMessageResponse> deleteCompetitor(@PathVariable Integer id) {
        log.info("Deleting competitor id: {}", id);
        manageCompetitorUseCase.deleteCompetitor(id);
        return ResponseEntity.ok(new GeneralMessageResponse("Competitor deleted successfully"));
    }
}
