package com.arbitaja.backend.scoring.core.domain.model;

import java.time.Instant;
import java.util.List;

/**
 * What a delete by filter would remove (spec 0024): the matching rows that count, their competitors
 * and criteria, and their first and last score time.
 */
public record HistorySummary(
    long count,
    List<NamedRef> competitors,
    List<NamedRef> criteria,
    Instant first,
    Instant last
) {
}
