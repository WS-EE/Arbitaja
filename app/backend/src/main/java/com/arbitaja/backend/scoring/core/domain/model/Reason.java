package com.arbitaja.backend.scoring.core.domain.model;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;

/**
 * The optional reason a person gives for adding, correcting, deleting or restoring scores, or for Set points
 * (spec 0035): trimmed, at most 500 characters, and blank means none.
 */
public final class Reason {

    public static final int MAX_LENGTH = 500;

    private Reason() {
    }

    /** The trimmed reason, or null when blank; 400 when longer than {@link #MAX_LENGTH}. */
    public static String of(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String trimmed = reason.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw ValidationException.reasonTooLong(MAX_LENGTH);
        }
        return trimmed;
    }
}
