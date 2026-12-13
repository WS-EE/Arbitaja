package com.arbitaja.backend.scoring.core.domain.model;

import java.util.List;
import java.util.UUID;

/**
 * The outcome of a delete (spec 0024).
 *
 * @param matched the rows the filter matched (the count the summary showed)
 * @param removed every row moved to the archive, correction chains included
 * @param nowCurrent for a single row: the row that counts now for that competitor and criterion, or null
 */
public record DeletedScores(UUID batchId, int matched, List<ScoringHistoryEntry> removed, ScoringHistoryEntry nowCurrent) {
}
