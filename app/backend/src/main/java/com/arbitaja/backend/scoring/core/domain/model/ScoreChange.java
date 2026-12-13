package com.arbitaja.backend.scoring.core.domain.model;

import lombok.Builder;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * One entry of the Score changes view (spec 0024): a correction, or one delete or restore.
 *
 * <p>For a correction: the score time, competitor, criterion, old and new points, who recorded the
 * original ({@code originalRecordedBy}) and who corrected it ({@code by}, {@code at}). For a delete
 * or restore: the batch, its filter and how many rows it moved.</p>
 */
@Builder
public record ScoreChange(
    Kind kind,
    Instant at,
    String by,
    Integer rowId,
    Integer replacesId,
    Instant scoreTime,
    Integer competitorId,
    String competitorName,
    Integer criterionId,
    String criterionName,
    Double oldPoints,
    Double newPoints,
    String originalRecordedBy,
    UUID batchId,
    Map<String, Object> filter,
    Integer rowCount,
    /** The correction's or the batch's reason (spec 0035), or null. */
    String reason
) {

    public enum Kind {
        CORRECTED, DELETED, RESTORED
    }
}
