package com.arbitaja.backend.competition.core.domain.model;

import java.time.Duration;
import java.time.Instant;

/**
 * How long deleted competitions and score rows wait before the purge removes them (spec 0024,
 * {@code DELETED_DATA_RETENTION_DAYS}).
 */
public record DeletedDataRetention(int days) {

    public DeletedDataRetention {
        if (days < 1) {
            throw new IllegalArgumentException("DELETED_DATA_RETENTION_DAYS must be at least 1, got " + days);
        }
    }

    /** When something deleted at {@code deletedAt} is purged. */
    public Instant purgeDateOf(Instant deletedAt) {
        return deletedAt.plus(Duration.ofDays(days));
    }

    /** Anything deleted before this moment is due for the purge. */
    public Instant cutoff(Instant now) {
        return now.minus(Duration.ofDays(days));
    }
}
