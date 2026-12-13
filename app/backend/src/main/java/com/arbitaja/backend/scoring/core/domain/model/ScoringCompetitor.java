package com.arbitaja.backend.scoring.core.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Slim competitor projection used by scoring use cases. The display name comes from the
 * {@code competition_competitor_person} view, which holds the rule (full name, school or alias by
 * {@code public_display_name_type}) once for every module (spec 0034, decisions/0035.*).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class ScoringCompetitor {

    private Integer id;
    private String alias;
    private String fullName;
    private String schoolName;
    private Integer publicDisplayNameType;
    private String displayName;

    public String resolvedDisplayName() {
        return displayName;
    }
}
