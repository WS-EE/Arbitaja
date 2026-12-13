package com.arbitaja.backend.scoring.core.domain.model;

import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

/**
 * The score history table's filters (spec 0024), also used to delete by filter. Every filter is
 * optional; {@code from} and {@code to} include their ends and apply to the score time.
 *
 * @param includeReplaced also list rows replaced by a correction
 * @param includeDeleted  also list deleted rows (from the archive table)
 * @param batchId         only the rows of one delete or restore
 */
@Builder
public record HistoryFilter(
    Integer competitorId,
    Integer criterionId,
    Instant from,
    Instant to,
    boolean includeReplaced,
    boolean includeDeleted,
    UUID batchId
) {

    public static HistoryFilter none() {
        return HistoryFilter.builder().build();
    }

    /** The parts that select rows to delete: who, what and when (never replaced or deleted rows). */
    public HistoryFilter forDeleting() {
        return new HistoryFilter(competitorId, criterionId, from, to, false, false, null);
    }
}
