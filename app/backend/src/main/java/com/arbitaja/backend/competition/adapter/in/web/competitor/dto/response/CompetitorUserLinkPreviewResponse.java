package com.arbitaja.backend.competition.adapter.in.web.competitor.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** Spec 0034: what linking a competitor to a user would change. */
public record CompetitorUserLinkPreviewResponse(
    @NotNull
    @JsonProperty("competitor_id")
    Integer competitorId,
    String alias,
    @NotNull
    Person competitor,
    @NotNull
    @JsonProperty("user_id")
    Integer userId,
    String username,
    @NotNull
    Person user,
    @NotNull
    @JsonProperty("differing_fields")
    @Schema(description = "full_name, email, school: where the competitor's data and the user's differ")
    List<String> differingFields,
    @NotNull
    @JsonProperty("kept_in_competitions")
    @Schema(description = "Published competitions that will keep showing the competitor's own data")
    List<String> keptInCompetitions
) {
    @Schema(name = "CompetitorUserLinkPerson")
    public record Person(
        @JsonProperty("full_name")
        String fullName,
        String email,
        @JsonProperty("school_id")
        Integer schoolId,
        @JsonProperty("school_name")
        String schoolName
    ) {
    }
}
