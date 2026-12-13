package com.arbitaja.backend.scoring.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * A name or a one-per-something rule that is already taken (spec 0023): 409.
 */
public class DuplicateEntityException extends DomainException {

    public DuplicateEntityException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public static DuplicateEntityException named(String what, String name) {
        return new DuplicateEntityException("This competition already has a " + what + " called '" + name + "'");
    }

    public static DuplicateEntityException checkOfCriterion(String criterionName) {
        return new DuplicateEntityException("Criterion '" + criterionName + "' already has a check in this competition");
    }
}
