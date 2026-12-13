package com.arbitaja.backend.scoring.adapter.util;

import com.arbitaja.backend.scoring.adapter.in.web.history.dto.request.AddScoringHistoryRequest;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.DeletedScoresResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.HistoryFilterOptionsResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.HistoryRefResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.HistorySummaryResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoreChangeResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoreOutputResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoringHistoryEntryResponse;
import com.arbitaja.backend.scoring.adapter.in.web.history.dto.response.ScoringHistoryRowResponse;
import com.arbitaja.backend.scoring.core.domain.model.DeletedScores;
import com.arbitaja.backend.scoring.core.domain.model.HistoryFilterOptions;
import com.arbitaja.backend.scoring.core.domain.model.HistorySummary;
import com.arbitaja.backend.scoring.core.domain.model.NamedRef;
import com.arbitaja.backend.scoring.core.domain.model.ScoreChange;
import com.arbitaja.backend.scoring.core.domain.model.ScoreOutput;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryRow;
import com.arbitaja.backend.scoring.core.port.in.history.RecordScoringHistoryUseCase;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ScoringHistoryWebMapper {

    public RecordScoringHistoryUseCase.RecordScoringCommand toCommand(AddScoringHistoryRequest request,
                                                                     Integer recordedByUserId,
                                                                     String recordedByUsername,
                                                                     Integer competitionLimit) {
        return RecordScoringHistoryUseCase.RecordScoringCommand.builder()
            .competitionId(request.competitionId())
            .competitorId(request.competitorId())
            .scoringCriterionId(request.criteriaId())
            .points(request.points())
            .recordedByUserId(recordedByUserId)
            .recordedByUsername(recordedByUsername)
            .competitionLimit(competitionLimit)
            .build();
    }

    public ScoringHistoryEntryResponse toResponse(ScoringHistoryEntry entry) {
        return new ScoringHistoryEntryResponse(
            entry.getId(),
            entry.getCompetitionId(),
            entry.getCompetitorId(),
            entry.getScoringCriterionId(),
            entry.getScoringCriterionName(),
            entry.getPointsGiven(),
            entry.getCreatedAt()
        );
    }

    public ScoringHistoryRowResponse toResponse(ScoringHistoryRow row) {
        return new ScoringHistoryRowResponse(row.id(), row.scoreTime(), row.competitorId(), row.competitorName(),
            row.competitorEnrolled(), row.criterionId(), row.criterionName(), row.criterionLinked(), row.points(),
            row.totalPoints(), row.recordedBy(), row.current(), row.replacesId(), row.replacedById(), row.correctedAt(),
            row.outsideCompetitionTime(), row.deleted(), row.deletedAt(), row.deletedBy(), row.scoringCheckId(),
            row.reason(), row.deletionReason(), row.outputScoreId());
    }

    public ScoreChangeResponse toResponse(ScoreChange change) {
        return new ScoreChangeResponse(change.kind().name(), change.at(), change.by(), change.rowId(),
            change.replacesId(), change.scoreTime(), change.competitorId(), change.competitorName(),
            change.criterionId(), change.criterionName(), change.oldPoints(), change.newPoints(),
            change.originalRecordedBy(), change.batchId(), change.filter(), change.rowCount(), change.reason());
    }

    public ScoreOutputResponse toResponse(ScoreOutput output) {
        return new ScoreOutputResponse(output.scoreId(), output.basedOnScoreId(), output.stdout(), output.stderr(),
            output.stderrStored(), output.runId(), output.runStartedAt());
    }

    public HistorySummaryResponse toResponse(HistorySummary summary) {
        return new HistorySummaryResponse(summary.count(), refs(summary.competitors()), refs(summary.criteria()),
            summary.first(), summary.last());
    }

    public HistoryFilterOptionsResponse toResponse(HistoryFilterOptions options) {
        return new HistoryFilterOptionsResponse(refs(options.competitors()), refs(options.criteria()));
    }

    public DeletedScoresResponse toResponse(DeletedScores deleted) {
        return new DeletedScoresResponse(deleted.batchId(), deleted.matched(), toResponses(deleted.removed()),
            deleted.nowCurrent() == null ? null : toResponse(deleted.nowCurrent()));
    }

    public List<ScoringHistoryEntryResponse> toResponses(List<ScoringHistoryEntry> entries) {
        return entries.stream().map(this::toResponse).toList();
    }

    private static List<HistoryRefResponse> refs(List<NamedRef> refs) {
        return refs.stream().map(ref -> new HistoryRefResponse(ref.id(), ref.name(), ref.active(), ref.totalPoints(), ref.manual())).toList();
    }
}
