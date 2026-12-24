package com.arbitaja.backend.scoring.core.domain.model.check;

import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

/**
 * The latest run of one check for one competitor (spec 0023). Its output comes from competitors' machines,
 * so it is untrusted: stored cut to 4 KB and shown only as plain text (decisions/0006.*).
 */
@Getter
@Builder(toBuilder = true)
public class CheckRun {

    public static final int MAX_OUTPUT_BYTES = 4096;

    private Integer checkId;
    private Integer criterionId;
    private Integer competitorId;
    private Integer agentId;
    private UUID runId;
    private Outcome outcome;
    private Double points;
    private String stdout;
    private String stderr;
    private Instant startedAt;
    private Instant receivedAt;
    private Integer durationMs;

    /** The text cut to at most 4 KB of UTF-8, never in the middle of a character. */
    public static String cut(String text) {
        if (text == null) {
            return null;
        }
        // PostgreSQL text cannot store NUL. Count the replacement's three UTF-8 bytes toward the limit.
        String normalized = text.replace('\0', '\uFFFD');
        byte[] bytes = normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length <= MAX_OUTPUT_BYTES) {
            return normalized;
        }
        int end = MAX_OUTPUT_BYTES;
        while (end > 0 && (bytes[end] & 0xC0) == 0x80) {
            end--;
        }
        return new String(bytes, 0, end, java.nio.charset.StandardCharsets.UTF_8);
    }
}
