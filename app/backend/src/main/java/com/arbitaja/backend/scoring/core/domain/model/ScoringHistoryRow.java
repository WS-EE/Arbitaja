package com.arbitaja.backend.scoring.core.domain.model;

import lombok.Builder;

import java.time.Instant;

/**
 * One row of a competition's score history table (spec 0024): a live row, a replaced row behind
 * a correction, or a deleted row from the archive table.
 *
 * @param competitorEnrolled false when the competitor has been removed from the competition
 * @param criterionLinked    false when the criterion is no longer linked to the competition
 * @param current            the row that counts for its competitor and criterion
 * @param replacedById       the correction that replaced this row, or null
 * @param reason             why a person recorded or corrected it (spec 0035), or null
 * @param deletionReason     why it was deleted, for a deleted row (spec 0035), or null
 * @param outputScoreId      the row whose check output this row shows: itself, the nearest row up its correction
 *                           chain that has output, or null when none has (spec 0035)
 */
@Builder(toBuilder = true)
public record ScoringHistoryRow(
    Integer id,
    Instant scoreTime,
    Integer competitorId,
    String competitorName,
    boolean competitorEnrolled,
    Integer criterionId,
    String criterionName,
    boolean criterionLinked,
    Double points,
    Double totalPoints,
    String recordedBy,
    boolean current,
    Integer replacesId,
    Integer replacedById,
    Instant correctedAt,
    boolean outsideCompetitionTime,
    boolean deleted,
    Instant deletedAt,
    String deletedBy,
    Integer scoringCheckId,
    String reason,
    String deletionReason,
    Integer outputScoreId
) {
}
