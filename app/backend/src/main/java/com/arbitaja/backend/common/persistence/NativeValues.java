package com.arbitaja.backend.common.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Converts the column values of native queries, whose Java types depend on the driver and Hibernate.
 * Every persistence adapter that reads native rows uses it, instead of casting by hand (spec 0032).
 */
public final class NativeValues {

    private NativeValues() {
    }

    public static Integer integer(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }

    public static Long longValue(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    public static Double decimal(Object value) {
        return value == null ? null : ((Number) value).doubleValue();
    }

    public static boolean bool(Object value) {
        return Boolean.TRUE.equals(value);
    }

    public static String text(Object value) {
        return value == null ? null : value.toString();
    }

    public static UUID uuid(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof UUID id ? id : UUID.fromString(value.toString());
    }

    public static Instant instant(Object value) {
        return switch (value) {
            case null -> null;
            case Instant moment -> moment;
            case Timestamp timestamp -> timestamp.toInstant();
            case OffsetDateTime offset -> offset.toInstant();
            case ZonedDateTime zoned -> zoned.toInstant();
            case LocalDateTime local -> local.atZone(ZoneId.systemDefault()).toInstant();
            default -> throw new IllegalArgumentException("Not a time: " + value.getClass());
        };
    }

    public static Timestamp timestamp(Object value) {
        Instant moment = instant(value);
        return moment == null ? null : Timestamp.from(moment);
    }

    /** A PostgreSQL array literal for {@code CAST(:ids AS integer[])}. */
    public static String intArray(Collection<Integer> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}"));
    }

    /** A PostgreSQL array literal for {@code CAST(:keys AS bigint[])}. */
    public static String longArray(Collection<Long> values) {
        return values.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}"));
    }
}
