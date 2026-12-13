package com.arbitaja.backend.scoring.core.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScoringCompetitorTest {

    /** The rule lives in the competition_competitor_person view (spec 0034); the model only carries its result. */
    @Test
    void resolvedDisplayNameIsTheViewsDisplayName() {
        ScoringCompetitor competitor = ScoringCompetitor.builder()
            .alias("alias")
            .fullName("Full Name")
            .publicDisplayNameType(1)
            .displayName("Full Name")
            .build();

        assertEquals("Full Name", competitor.resolvedDisplayName());
    }
}
