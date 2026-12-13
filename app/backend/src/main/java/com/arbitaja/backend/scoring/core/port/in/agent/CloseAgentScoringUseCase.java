package com.arbitaja.backend.scoring.core.port.in.agent;

import lombok.NonNull;

/**
 * Closing agent scoring by hand (spec 0023, decisions/0028.*): at the end time or later; it can be reopened.
 */
public interface CloseAgentScoringUseCase {

    void close(@NonNull Integer competitionId, @NonNull String username);

    void reopen(@NonNull Integer competitionId);
}
