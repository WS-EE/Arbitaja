package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

/** A competition and whether it may use the server's default logins (spec 0042). */
public record BuiltinCompetitionChoiceResponse(
    @NotNull @JsonProperty("competition_id") Integer competitionId,
    @NotNull String name,
    @NotNull Boolean archived,
    @NotNull @JsonProperty("use_server_logins") Boolean useServerLogins
) {
}
