package com.arbitaja.backend.competition.core.domain.model;

import java.util.List;

/**
 * What one purge run removed (spec 0024), for the {@code DELETED_DATA_PURGED} audit event.
 */
public record PurgeResult(
    List<String> competitionNames,
    long scores,
    long competitors,
    long criteria,
    long deletedScoreRows
) {

    public boolean isEmpty() {
        return competitionNames.isEmpty() && deletedScoreRows == 0;
    }
}
