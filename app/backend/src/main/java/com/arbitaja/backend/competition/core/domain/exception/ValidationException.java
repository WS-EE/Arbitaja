package com.arbitaja.backend.competition.core.domain.exception;

import org.springframework.http.HttpStatus;

/** Input that breaks a domain rule (400). */
public class ValidationException extends DomainException {

    public ValidationException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }

    public static ValidationException timesRequired() {
        return new ValidationException("Start and end time are required");
    }

    public static ValidationException endNotAfterStart() {
        return new ValidationException("The end time must be after the start time");
    }

    public static ValidationException showtimeOutsideCompetition() {
        return new ValidationException("The score show time must be between the start and the end time");
    }

    public static ValidationException unknownStatus() {
        return new ValidationException("status: must be one of all, upcoming, ongoing, finished");
    }
}
