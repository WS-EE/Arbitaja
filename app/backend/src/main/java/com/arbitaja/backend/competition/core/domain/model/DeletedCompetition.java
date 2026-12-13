package com.arbitaja.backend.competition.core.domain.model;

import java.time.Instant;

/**
 * A row of the Deleted competitions list (spec 0024): who deleted it, when, how many scores it holds
 * and when the purge removes it.
 */
public record DeletedCompetition(
    Integer id,
    String name,
    Instant deletedAt,
    String deletedByUsername,
    long scoreCount,
    Instant purgeDate
) {

    public DeletedCompetition withPurgeDate(Instant date) {
        return new DeletedCompetition(id, name, deletedAt, deletedByUsername, scoreCount, date);
    }
}
