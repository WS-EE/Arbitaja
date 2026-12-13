package com.arbitaja.backend.competition.adapter.in.web;

import com.arbitaja.backend.common.web.ErrorResponse;
import com.arbitaja.backend.common.web.ModuleExceptionHandler;
import com.arbitaja.backend.competition.core.domain.exception.DomainException;
import com.arbitaja.backend.competition.core.domain.exception.DuplicateEntityException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Exception handler for the competition module: its domain exceptions, plus what {@link ModuleExceptionHandler} shares.
 */
// After common/web/RequestErrorHandler, which answers Spring's own request errors (spec 0002).
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RestControllerAdvice(basePackages = "com.arbitaja.backend.competition")
public class CompetitionExceptionHandler extends ModuleExceptionHandler {

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ErrorResponse> handleDomainException(DomainException ex) {
        return domainError(ex, ex.getStatus(), ex instanceof DuplicateEntityException);
    }
}
