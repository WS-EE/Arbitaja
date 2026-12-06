package com.arbitaja.backend.common.web;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Shape of every error body the API returns ({@code {"error": ..., "message": ...}}).
 *
 * <p>The module exception handlers build this shape; it is registered in the OpenAPI
 * document by {@code OpenApiConfig} so the frontend's generated types contain it.</p>
 */
@Schema(description = "Error returned by the API")
public record ErrorResponse(
    @Schema(description = "Short error category", example = "Object not found")
    String error,
    @Schema(description = "Human-readable error message", example = "Competition not found with id: 1")
    String message
) {
}
