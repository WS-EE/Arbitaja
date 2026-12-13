package com.arbitaja.backend.pam.core.port.in.purge;

import lombok.NonNull;

import java.util.Collection;

/**
 * PAM's part of the daily purge (spec 0024): when a deleted competition is removed for good, its role
 * assignments, the API keys limited to it and its agents' script users go with it. Runs in the caller's
 * transaction.
 */
public interface PurgeCompetitionAccessUseCase {

    /**
     * @param scriptUserIds the users behind the competition's scoring agents (spec 0023); only users whose
     *                      password login is off are removed
     */
    void purgeCompetition(@NonNull Integer competitionId, @NonNull Collection<Integer> scriptUserIds);
}
