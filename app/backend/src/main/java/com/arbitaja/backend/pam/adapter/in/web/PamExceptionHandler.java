package com.arbitaja.backend.pam.adapter.in.web;

import com.arbitaja.backend.common.web.ErrorResponse;
import com.arbitaja.backend.common.web.ModuleExceptionHandler;
import com.arbitaja.backend.pam.core.domain.exception.DomainException;
import com.arbitaja.backend.pam.core.domain.exception.DuplicateEntityException;
import lombok.extern.log4j.Log4j2;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Exception handler for the PAM module: its domain exceptions, plus what {@link ModuleExceptionHandler} shares.
 */
// After common/web/RequestErrorHandler, which answers Spring's own request errors (spec 0002).
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RestControllerAdvice(basePackages = "com.arbitaja.backend.pam")
@Log4j2
public class PamExceptionHandler extends ModuleExceptionHandler {

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ErrorResponse> handleDomainException(DomainException ex) {
        return domainError(ex, ex.getStatus(), ex instanceof DuplicateEntityException);
    }

    /** Java's NPE messages name internal classes and methods, so they go to the log only. */
    @ExceptionHandler(NullPointerException.class)
    public ResponseEntity<ErrorResponse> handleNullPointerException(NullPointerException ex) {
        log.error("Null pointer exception: ", ex);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(new ErrorResponse("Required field is null", "A required field is missing"));
    }
}
