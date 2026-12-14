package com.arbitaja.backend.competition.core.domain.model;

import java.util.List;

/**
 * What one purge run removed (spec 0024), and the deleted competitions it couldn't remove (spec 0041): those stay
 * deleted and restorable, and the next run tries them again.
 */
public record PurgeResult(
    List<String> competitionNames,
    long scores,
    long competitors,
    long criteria,
    long deletedScoreRows,
    List<Integer> failedCompetitionIds
) {

    public boolean isEmpty() {
        return competitionNames.isEmpty() && competitors == 0 && criteria == 0 && deletedScoreRows == 0;
    }
}
