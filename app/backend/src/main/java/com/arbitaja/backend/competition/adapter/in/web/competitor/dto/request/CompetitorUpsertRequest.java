package com.arbitaja.backend.competition.adapter.in.web.competitor.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CompetitorUpsertRequest(
    @NotBlank
    String alias,
    @NotNull
    @JsonProperty("public_display_name_type")
    Integer publicDisplayNameType,
    @JsonProperty("full_name")
    String fullName,
    String email,
    @JsonProperty("school_id")
    Integer schoolId,
    @JsonProperty("competition_id")
    Integer competitionId,
    @JsonProperty("user_id")
    @Schema(description = "Create only (spec 0034): link the new competitor to this user; its name, email and school "
        + "are then a copy of the user's. Needs ASSIGN_ROLES and every permission the user holds. Ignored on edit: "
        + "use PUT /v2/competitor/{id}/user.")
    Integer userId
) {
}

