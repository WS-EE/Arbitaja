package com.arbitaja.backend.competition.core.domain.model;

import java.time.Instant;

/**
 * An archived or deleted competition that keeps a competitor in use (spec 0024): its competitors can't
 * change while it is archived, and stay until the purge once it is deleted.
 */
public record CompetitionUse(Integer competitionId, String competitionName, Instant archivedAt, Instant deletedAt) {

    public boolean isDeleted() {
        return deletedAt != null;
    }
}
