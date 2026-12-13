package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The names every audit entry about one score carries (spec 0032): the ids have no foreign keys, so the
 * names keep the entry readable after a rename or delete.
 */
public final class ScoringAuditDetails {

    private ScoringAuditDetails() {
    }

    public static Map<String, Object> ofScore(ScoringCompetition competition, Integer competitorId,
                                              Integer criterionId, String criterionName) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("competitor_id", competitorId);
        details.put("criterion_id", criterionId);
        details.put("criterion_name", criterionName);
        return details;
    }
}
