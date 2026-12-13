package com.arbitaja.backend.pam.adapter.in.web;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.arbitaja.backend.common.web.ErrorResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PamExceptionHandlerTest {

    private final PamExceptionHandler handler = new PamExceptionHandler();

    @Test
    void nullPointerAnswersWithFixedMessageNotJavaInternals() {
        NullPointerException ex = new NullPointerException(
            "Cannot invoke \"String.trim()\" because the return value of \"SodConstraintRequest.name()\" is null");

        ResponseEntity<ErrorResponse> response = handler.handleNullPointerException(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("A required field is missing", response.getBody().message());
    }
}
