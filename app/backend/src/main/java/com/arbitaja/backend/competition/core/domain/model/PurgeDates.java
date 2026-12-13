package com.arbitaja.backend.competition.core.domain.model;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * How messages name a purge date: the day, in UTC (spec 0024).
 */
public final class PurgeDates {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC);

    private PurgeDates() {
    }

    public static String format(Instant purgeDate) {
        return DAY.format(purgeDate);
    }
}
