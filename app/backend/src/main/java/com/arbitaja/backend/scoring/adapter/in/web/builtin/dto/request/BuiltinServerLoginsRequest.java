package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/** Whether a competition may use the server's default logins (spec 0042). */
public record BuiltinServerLoginsRequest(
    @NotNull @JsonProperty("use_server_logins") Boolean useServerLogins
) {
}
