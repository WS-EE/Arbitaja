package com.arbitaja.backend.scoring.adapter.in.web.history;

import com.arbitaja.backend.common.PagedResponse;
import com.arbitaja.backend.scoring.adapter.in.web.annotations.RequiresScoringPermission;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.request.AddScoreInAppRequest;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.request.CorrectScoreRequest;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.request.RestoreScoresRequest;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.DeletedScoresResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.HistoryFilterOptionsResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.HistorySummaryResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoreChangeResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoreOutputResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoringHistoryEntryResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoringHistoryRowResponse;
import com.arbitaja.backend.scoring.adapter.util.ScoringHistoryWebMapper;
import com.arbitaja.backend.scoring.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.scoring.core.domain.model.HistoryFilter;
import com.arbitaja.backend.scoring.core.port.in.history.GetScoringHistoryUseCase;
import com.arbitaja.backend.scoring.core.port.in.history.ManageScoringHistoryUseCase;
import com.arbitaja.backend.scoring.core.port.in.history.RecordScoringHistoryUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.DELETE_SCORING_RESULTS;
import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.EDIT_SCORING_HISTORY;
import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.RECORD_SCORING_RESULTS;
import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.VIEW_SCORING_CHECKS;
import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.VIEW_SCORING_HISTORY;

/**
 * The score history of one competition (spec 0024): the history table, the Add score form, corrections,
 * deletes, restores and the Score changes view. Every endpoint needs a login session (an
 * {@code X-API-KEY} alone gets 401 from the security chain) and checks its keys in the competition in
 * the path; a row of another competition answers 404.
 */
@RestController
@RequestMapping("/v2/scoring/history/competition/{competitionId}")
@RequiredArgsConstructor
@Log4j2
public class ScoringHistoryTableControllerV2 {

    private static final int MAX_PAGE_SIZE = 200;
    private static final String REASON = "Why, up to 500 characters; blank means none";

    private final GetScoringHistoryUseCase getHistory;
    private final ManageScoringHistoryUseCase manageHistory;
    private final RecordScoringHistoryUseCase recordHistory;
    private final ScoringHistoryWebMapper mapper;

    @PostMapping
    @RequiresScoringPermission(value = RECORD_SCORING_RESULTS, competitionParam = "competitionId")
    @Operation(summary = "Add a score in the app",
        description = "The Add score form: records a score as the logged-in user at the server's time, by the rules of "
            + "POST /v2/scoring/history (running competition, linked criterion, enrolled competitor, 0 up to the total).")
    public ResponseEntity<ScoringHistoryEntryResponse> addScore(@PathVariable Integer competitionId,
                                                                @RequestBody @Valid AddScoreInAppRequest request) {
        return ResponseEntity.status(201).body(mapper.toResponse(recordHistory.recordScoreInApp(
            RecordScoringHistoryUseCase.AddScoreInAppCommand.builder()
                .competitionId(competitionId)
                .competitorId(request.competitorId())
                .criterionId(request.criteriaId())
                .points(request.points())
                .reason(request.reason())
                .username(username())
                .build())));
    }

    @GetMapping
    @RequiresScoringPermission(value = VIEW_SCORING_HISTORY, competitionParam = "competitionId")
    @Operation(summary = "List the score history",
        description = "Every recorded score of the competition, newest first, 50 a page. Replaced and deleted rows only "
            + "with replaced=true and deleted=true; batch_id lists the rows of one delete or restore.")
    public ResponseEntity<PagedResponse<ScoringHistoryRowResponse>> listHistory(
        @PathVariable Integer competitionId,
        @RequestParam(name = "competitor_id", required = false) Integer competitorId,
        @RequestParam(name = "criteria_id", required = false) Integer criteriaId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
        @RequestParam(defaultValue = "false") boolean replaced,
        @RequestParam(defaultValue = "false") boolean deleted,
        @RequestParam(name = "batch_id", required = false) UUID batchId,
        @PageableDefault(size = 50) Pageable pageable
    ) {
        HistoryFilter filter = new HistoryFilter(competitorId, criteriaId, from, to, replaced, deleted, batchId);
        return ResponseEntity.ok(PagedResponse.from(
            getHistory.listHistory(competitionId, filter, limited(pageable)).map(mapper::toResponse)));
    }

    @GetMapping("/filters")
    @RequiresScoringPermission(value = VIEW_SCORING_HISTORY, competitionParam = "competitionId")
    @Operation(summary = "Competitors and criteria for the history filters",
        description = "Everyone enrolled or scored and every criterion linked or scored, with removed and unlinked ones marked.")
    public ResponseEntity<HistoryFilterOptionsResponse> filterOptions(@PathVariable Integer competitionId) {
        return ResponseEntity.ok(mapper.toResponse(getHistory.filterOptions(competitionId)));
    }

    @GetMapping("/changes")
    @RequiresScoringPermission(value = VIEW_SCORING_HISTORY, competitionParam = "competitionId")
    @Operation(summary = "List score changes",
        description = "Corrections, deletes and restores of the competition's scores, newest first. person is a username.")
    public ResponseEntity<PagedResponse<ScoreChangeResponse>> listChanges(
        @PathVariable Integer competitionId,
        @RequestParam(name = "competitor_id", required = false) Integer competitorId,
        @RequestParam(name = "criteria_id", required = false) Integer criteriaId,
        @RequestParam(required = false) String person,
        @PageableDefault(size = 50) Pageable pageable
    ) {
        return ResponseEntity.ok(PagedResponse.from(
            getHistory.listChanges(competitionId, competitorId, criteriaId, person, limited(pageable)).map(mapper::toResponse)));
    }

    @PostMapping("/{scoreId}/corrections")
    @RequiresScoringPermission(value = {EDIT_SCORING_HISTORY, VIEW_SCORING_HISTORY}, competitionParam = "competitionId")
    @Operation(summary = "Correct a score",
        description = "Adds a correction row with the same score time that replaces the row; the old row stays. "
            + "409 if the row is already replaced or the scores are published.")
    public ResponseEntity<ScoringHistoryEntryResponse> correct(@PathVariable Integer competitionId,
                                                               @PathVariable Integer scoreId,
                                                               @RequestBody @Valid CorrectScoreRequest request) {
        return ResponseEntity.status(201).body(mapper.toResponse(
            manageHistory.correct(competitionId, scoreId, request.points(), request.reason(), username())));
    }

    @DeleteMapping("/{scoreId}")
    @RequiresScoringPermission(value = {DELETE_SCORING_RESULTS, VIEW_SCORING_HISTORY}, competitionParam = "competitionId")
    @Operation(summary = "Delete a score",
        description = "Moves the row and its whole correction chain to the archive until the purge, and returns them "
            + "with the row that counts now.")
    public ResponseEntity<DeletedScoresResponse> deleteOne(@PathVariable Integer competitionId,
                                                           @PathVariable Integer scoreId,
                                                           @Parameter(description = REASON)
                                                           @RequestParam(required = false) String reason) {
        return ResponseEntity.ok(mapper.toResponse(manageHistory.deleteOne(competitionId, scoreId, reason, username())));
    }

    @GetMapping("/summary")
    @RequiresScoringPermission(value = {DELETE_SCORING_RESULTS, VIEW_SCORING_HISTORY}, competitionParam = "competitionId")
    @Operation(summary = "Summarize scores matching the filters",
        description = "What Delete all matching would remove: the count, competitors, criteria, first and last score time.")
    public ResponseEntity<HistorySummaryResponse> summarize(
        @PathVariable Integer competitionId,
        @RequestParam(name = "competitor_id", required = false) Integer competitorId,
        @RequestParam(name = "criteria_id", required = false) Integer criteriaId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to
    ) {
        HistoryFilter filter = new HistoryFilter(competitorId, criteriaId, from, to, false, false, null);
        return ResponseEntity.ok(mapper.toResponse(getHistory.summarize(competitionId, filter)));
    }

    @DeleteMapping
    @RequiresScoringPermission(value = {DELETE_SCORING_RESULTS, VIEW_SCORING_HISTORY}, competitionParam = "competitionId")
    @Operation(summary = "Delete all scores matching the filters",
        description = "Supply the exact competition_name and expected_count. HTTP 409 if the name or the "
            + "number of matching rows has changed.")
    public ResponseEntity<DeletedScoresResponse> deleteMatching(
        @PathVariable Integer competitionId,
        @RequestParam(name = "expected_count") long expectedCount,
        @RequestParam(name = "competition_name") String competitionName,
        @RequestParam(name = "competitor_id", required = false) Integer competitorId,
        @RequestParam(name = "criteria_id", required = false) Integer criteriaId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
        @Parameter(description = REASON) @RequestParam(required = false) String reason
    ) {
        HistoryFilter filter = new HistoryFilter(competitorId, criteriaId, from, to, false, false, null);
        log.info("Deleting scores of competition {} matching {}, expecting {}", competitionId, filter, expectedCount);
        return ResponseEntity.ok(mapper.toResponse(
            manageHistory.deleteMatching(competitionId, filter, expectedCount, competitionName, reason, username())));
    }

    @PostMapping("/restore")
    @RequiresScoringPermission(value = {DELETE_SCORING_RESULTS, VIEW_SCORING_HISTORY}, competitionParam = "competitionId")
    @Operation(summary = "Restore deleted scores",
        description = "Puts deleted rows back with their original ids, times and correction chains.")
    public ResponseEntity<List<ScoringHistoryEntryResponse>> restore(@PathVariable Integer competitionId,
                                                                     @RequestBody @Valid RestoreScoresRequest request) {
        return ResponseEntity.ok(mapper.toResponses(manageHistory.restore(competitionId, request.ids(), request.reason(), username())));
    }

    @GetMapping("/{scoreId}/output")
    @RequiresScoringPermission(value = {VIEW_SCORING_HISTORY, VIEW_SCORING_CHECKS}, competitionParam = "competitionId")
    @Operation(summary = "The check output behind a score",
        description = "Standard output and error of the run a live or deleted score came from; for a correction, of "
            + "the nearest row up its chain that has output. Untrusted: show it as plain text.")
    public ResponseEntity<ScoreOutputResponse> output(@PathVariable Integer competitionId,
                                                      @PathVariable Integer scoreId) {
        return ResponseEntity.ok(mapper.toResponse(getHistory.getOutput(competitionId, scoreId)));
    }

    private static Pageable limited(Pageable pageable) {
        int size = Math.min(Math.max(pageable.getPageSize(), 1), MAX_PAGE_SIZE);
        return PageRequest.of(pageable.getPageNumber(), size);
    }

    private static String username() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            throw new AuthenticationRequiredException();
        }
        return auth.getName();
    }
}
