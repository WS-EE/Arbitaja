package com.arbitaja.backend.competition.core.domain.model;

import lombok.*;

/**
 * Competitor projection for read-side competition views.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class CompetitionCompetitor {

    private Integer id;
    private String fullName;
    private String alias;
    private Integer publicDisplayNameType;
    private CompetitorPersonalData personalData;

    /** The linked user (spec 0034), or null. */
    private Integer userId;
    /**
     * The name anyone may see: full name, school name or alias, as the competitor's display type says (spec 0015).
     * Computed by the {@code competition_competitor_person} view, the one place that holds the rule (spec 0034).
     */
    private String displayName;

    public String displayName() {
        return displayName;
    }
}
