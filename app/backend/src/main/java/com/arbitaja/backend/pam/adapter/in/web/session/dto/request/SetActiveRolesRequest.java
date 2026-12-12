package com.arbitaja.backend.pam.adapter.in.web.session.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SetActiveRolesRequest(
    @NotNull
    @JsonProperty("role_ids")
    @Schema(description = "The switchable roles to have on; every other switchable role goes off")
    List<Integer> roleIds
) {
}
