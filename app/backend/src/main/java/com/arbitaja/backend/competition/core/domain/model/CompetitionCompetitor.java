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

    /**
     * The name anyone may see: full name, school name or alias, as the competitor's
     * {@link PublicDisplayNameType} says (spec 0015). Keep in step with scoring's
     * {@code ScoringCompetitor.resolvedDisplayName}.
     */
    public String displayName() {
        return switch (PublicDisplayNameType.fromCode(publicDisplayNameType)) {
            case FULL_NAME -> fullName;
            case SCHOOL -> personalData != null && personalData.getSchool() != null
                ? personalData.getSchool().getName() : null;
            case ALIAS -> alias;
        };
    }
}

