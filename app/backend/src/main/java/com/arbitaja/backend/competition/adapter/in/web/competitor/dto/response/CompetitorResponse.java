package com.arbitaja.backend.competition.adapter.in.web.competitor.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record CompetitorResponse(
    @NotNull
    Integer id,
    String alias,
    @JsonProperty("public_display_name_type")
    Integer publicDisplayNameType,
    @JsonProperty("personal_data")
    @Schema(description = "The competitor's current data: the linked user's when linked, else its own (spec 0034)")
    PersonalDataResponse personalData,
    @Schema(description = "The linked user, or null (spec 0034)")
    LinkedUser user
) {
    @Schema(name = "CompetitorLinkedUser")
    public record LinkedUser(
        @NotNull
        Integer id,
        String username
    ) {
    }

    public record PersonalDataResponse(
        @NotNull
        Integer id,
        @JsonProperty("full_name")
        String fullName,
        String email,
        School school
    ) {
        public record School(
            @NotNull
            Integer id,
            String name
        ){}
    }
}

