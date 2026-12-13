package com.arbitaja.backend.pam.adapter.in.web.apikey.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "A new key. The secret is shown only in this response and can't be read again.")
public record CreatedApiKeyResponse(
    @NotNull ApiKeyResponse key,
    @NotNull @Schema(description = "Send it in the X-API-KEY header", example = "arb_Xk3f9QaZ...") String secret
) {
    /** Never prints the secret. */
    @Override
    public String toString() {
        return "CreatedApiKeyResponse[key=" + key + "]";
    }
}
