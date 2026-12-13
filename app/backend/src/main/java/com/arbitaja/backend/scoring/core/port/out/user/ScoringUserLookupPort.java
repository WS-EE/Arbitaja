package com.arbitaja.backend.scoring.core.port.out.user;

import lombok.NonNull;

import java.util.Optional;

/**
 * Finds the id of a logged-in user, to record who added or changed a score.
 */
public interface ScoringUserLookupPort {

    Optional<Integer> findUserId(@NonNull String username);
}
