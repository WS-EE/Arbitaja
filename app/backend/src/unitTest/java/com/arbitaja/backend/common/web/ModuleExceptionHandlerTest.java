package com.arbitaja.backend.common.web;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModuleExceptionHandlerTest {

    private final ModuleExceptionHandler handler = new ModuleExceptionHandler() { };

    private ErrorResponse domain(HttpStatus status, boolean duplicate) {
        ResponseEntity<ErrorResponse> response = handler.domainError(new RuntimeException("why"), status, duplicate);
        assertEquals(status, response.getStatusCode());
        return response.getBody();
    }

    @Test
    void everyModuleLabelsByStatus() {
        assertEquals(new ErrorResponse("Object not found", "why"), domain(HttpStatus.NOT_FOUND, false));
        assertEquals(new ErrorResponse("Forbidden", "why"), domain(HttpStatus.FORBIDDEN, false));
        assertEquals(new ErrorResponse("Invalid input", "why"), domain(HttpStatus.BAD_REQUEST, false));
        assertEquals(new ErrorResponse("Duplicate entry", "why"), domain(HttpStatus.CONFLICT, true));
        assertEquals(new ErrorResponse("Domain error", "why"), domain(HttpStatus.CONFLICT, false));
        assertEquals(new ErrorResponse("Domain error", "why"), domain(HttpStatus.UNAUTHORIZED, false));
    }

    @Test
    void unexpectedErrorsHideTheirCause() {
        ResponseEntity<ErrorResponse> response = handler.handleUnexpected(new IllegalStateException("internal detail"));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals(new ErrorResponse("Internal server error", "An unexpected error occurred"), response.getBody());
    }
}
