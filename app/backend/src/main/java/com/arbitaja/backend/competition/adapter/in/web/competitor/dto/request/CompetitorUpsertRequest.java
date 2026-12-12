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
    @JsonProperty("personal_data_id")
    Integer personalDataId,
    @JsonProperty("full_name")
    String fullName,
    String email,
    @JsonProperty("school_id")
    Integer schoolId,
    @JsonProperty("competition_id")
    Integer competitionId,
    @JsonProperty("link_to_user")
    @Schema(description = "Make the competitor the user who has this email: share that user's personal data. "
        + "Needs ASSIGN_ROLES and every permission the user holds.")
    Boolean linkToUser
) {
}

