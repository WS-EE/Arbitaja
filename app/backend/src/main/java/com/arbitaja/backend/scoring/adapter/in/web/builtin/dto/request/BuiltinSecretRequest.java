package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/**
 * A private key (unencrypted OpenSSH or PEM, at most 16 KB) or a password for a built-in agent login (spec
 * 0042). Write-only: it is never returned, and this record never prints it.
 */
public record BuiltinSecretRequest(
    @JsonProperty("host_id") Integer hostId,
    Boolean jump,
    @NotNull String kind,
    @NotNull String value
) {
    @Override
    public String toString() {
        return "BuiltinSecretRequest[hostId=" + hostId + ", jump=" + jump + ", kind=" + kind + "]";
    }
}
