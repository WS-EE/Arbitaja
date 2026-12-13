package com.arbitaja.backend.scoring.adapter.out.persistence.projection;

/**
 * Slim projection of the {@code competitor} table joined with personal data and school
 * needed for scoring display-name resolution.
 */
public interface ScoringCompetitorProjection {

    Integer getId();

    String getAlias();

    Integer getPublicDisplayNameType();

    String getFullName();

    String getSchoolName();

    /** From the {@code competition_competitor_person} view, which holds the display-name rule (spec 0034). */
    String getDisplayName();
}
