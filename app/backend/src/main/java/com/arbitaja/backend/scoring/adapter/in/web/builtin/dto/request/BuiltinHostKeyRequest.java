package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/**
 * A host key entered by hand for strict checking (spec 0042): the name the agent connects to (an address,
 * {@code [address]:port}, or the host's jump address), and the key as {@code <type> <base64>} or a
 * {@code known_hosts} / {@code ssh-keyscan} line.
 */
public record BuiltinHostKeyRequest(
    @NotNull @JsonProperty("host_name") String hostName,
    @NotNull String key
) {
}
