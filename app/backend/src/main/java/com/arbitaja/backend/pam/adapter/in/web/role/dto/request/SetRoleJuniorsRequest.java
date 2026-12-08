package com.arbitaja.backend.pam.adapter.in.web.role.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SetRoleJuniorsRequest(
    @NotNull
    @JsonProperty("junior_role_ids")
    @Schema(description = "Every role this role should inherit directly; the others are removed")
    List<Integer> juniorRoleIds
) {
}
