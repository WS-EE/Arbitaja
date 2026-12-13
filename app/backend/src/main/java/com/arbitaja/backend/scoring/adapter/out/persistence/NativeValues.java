package com.arbitaja.backend.scoring.adapter.out.persistence;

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
 */
final class NativeValues {

    private NativeValues() {
    }

    static Integer integer(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }

    static Long longValue(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    static Double decimal(Object value) {
        return value == null ? null : ((Number) value).doubleValue();
    }

    static boolean bool(Object value) {
        return Boolean.TRUE.equals(value);
    }

    static String text(Object value) {
        return value == null ? null : value.toString();
    }

    static UUID uuid(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof UUID id ? id : UUID.fromString(value.toString());
    }

    static Instant instant(Object value) {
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

    static Timestamp timestamp(Object value) {
        Instant moment = instant(value);
        return moment == null ? null : Timestamp.from(moment);
    }

    /** A PostgreSQL array literal for {@code CAST(:ids AS integer[])}. */
    static String intArray(Collection<Integer> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}"));
    }
}
