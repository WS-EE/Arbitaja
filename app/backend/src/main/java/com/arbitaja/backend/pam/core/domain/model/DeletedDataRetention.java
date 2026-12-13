package com.arbitaja.backend.pam.core.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * How long deleted competitions wait before the purge (spec 0024, {@code DELETED_DATA_RETENTION_DAYS}). PAM names
 * the purge day when a deleted competition blocks deleting its organizer; the other modules have their own copies.
 */
public record DeletedDataRetention(int days) {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC);

    public DeletedDataRetention {
        if (days < 1) {
            throw new IllegalArgumentException("DELETED_DATA_RETENTION_DAYS must be at least 1, got " + days);
        }
    }

    /** The purge day as messages name it: the day, in UTC. */
    public String purgeDayOf(Instant deletedAt) {
        return DAY.format(deletedAt.plus(Duration.ofDays(days)));
    }
}
