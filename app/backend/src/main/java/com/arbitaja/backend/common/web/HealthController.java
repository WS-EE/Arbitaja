package com.arbitaja.backend.common.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Liveness endpoint; the frontend polls it before rendering.
 */
@RestController
public class HealthController {

    @GetMapping("/health")
    @Operation(summary = "Health check", description = "Send OK if backend is up")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Send OK if backend is up")
    })
    public ResponseEntity<Void> health() {
        return ResponseEntity.ok().build();
    }
}
