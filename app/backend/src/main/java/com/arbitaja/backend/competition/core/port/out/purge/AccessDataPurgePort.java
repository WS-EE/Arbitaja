package com.arbitaja.backend.competition.core.port.out.purge;

import lombok.NonNull;

import java.util.Collection;

/**
 * PAM's part of the purge (spec 0024): role assignments and API keys in the competition, and its agents'
 * script users.
 */
public interface AccessDataPurgePort {

    void purgeCompetition(@NonNull Integer competitionId, @NonNull Collection<Integer> scriptUserIds);
}
