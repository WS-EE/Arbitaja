package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;

/**
 * A run's outcome (spec 0023): {@code pass} gives the criterion's total, {@code fail} gives 0, and
 * {@code error} (the check couldn't judge the work) changes nothing.
 */
public enum Outcome {
    PASS("pass"), FAIL("fail"), ERROR("error");

    private final String value;

    Outcome(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static Outcome of(String value) {
        for (Outcome outcome : values()) {
            if (outcome.value.equals(value)) {
                return outcome;
            }
        }
        throw new ValidationException("outcome: must be pass, fail or error");
    }

    /** The points the outcome gives, or null for {@code error}. */
    public Double points(Double totalPoints) {
        return switch (this) {
            case PASS -> totalPoints;
            case FAIL -> 0.0;
            case ERROR -> null;
        };
    }
}
