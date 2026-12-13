package com.arbitaja.backend.common.web;

import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;

/**
 * What every module's exception handler shares (spec 0032): the {@link ErrorResponse} body, one
 * {@code error} label per kind of answer, and logging (4xx at WARN without a stack trace, 500 at ERROR
 * with it). Each module extends it with {@code @RestControllerAdvice(basePackages = ...)} and its
 * {@code @Order}, and maps its own {@code DomainException} through {@link #domainError}; the base has
 * no annotations of its own, so it never applies outside a module.
 */
@Log4j2
public abstract class ModuleExceptionHandler {

    public static final String NOT_FOUND = "Object not found";
    public static final String DUPLICATE = "Duplicate entry";
    public static final String FORBIDDEN = "Forbidden";
    public static final String INVALID_INPUT = "Invalid input";
    public static final String DATA_CONFLICT = "Data conflict";
    public static final String DOMAIN_ERROR = "Domain error";
    public static final String INTERNAL = "Internal server error";

    /**
     * A module's domain exception: the label follows the status (404, 403, 400), a duplicate gets
     * {@code Duplicate entry}, anything else {@code Domain error}.
     */
    protected ResponseEntity<ErrorResponse> domainError(RuntimeException ex, HttpStatusCode status, boolean duplicate) {
        String label = duplicate ? DUPLICATE : switch (status.value()) {
            case 404 -> NOT_FOUND;
            case 403 -> FORBIDDEN;
            case 400 -> INVALID_INPUT;
            default -> DOMAIN_ERROR;
        };
        return respond(status, label, ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
        return respond(HttpStatus.BAD_REQUEST, INVALID_INPUT, ex.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        String message = DataIntegrityMessages.describe(ex);
        // The constraint's own text names tables and values: the log keeps it for whoever looks into it.
        log.warn("Data conflict: {} ({})", message, ex.getMostSpecificCause().getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(DATA_CONFLICT, message));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        log.error("Unexpected error: ", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(new ErrorResponse(INTERNAL, "An unexpected error occurred"));
    }

    /** A 4xx answer: logged at WARN with its message only, since it is an expected refusal. */
    protected static ResponseEntity<ErrorResponse> respond(HttpStatusCode status, String label, String message) {
        log.warn("{} {}: {}", status.value(), label, message);
        return ResponseEntity.status(status).body(new ErrorResponse(label, message));
    }
}
