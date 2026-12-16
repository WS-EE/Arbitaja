package com.arbitaja.backend.scoring.core.port.in.builtin;

import lombok.NonNull;

/**
 * What the backend does for the Server Built-in Agent by itself (spec 0042), with no person behind it.
 * Nothing happens unless {@code BUILTIN_AGENT_ENABLED} is on.
 */
public interface MaintainBuiltinAgentUseCase {

    /**
     * Gives a new competition its built-in agent, in the caller's transaction (creating a competition); its key
     * file and the configuration are written after the commit.
     */
    void ensureFor(@NonNull Integer competitionId);

    /**
     * At start-up and every 5 minutes: every live competition has the built-in agent; every enabled one has a
     * key file with an active key that isn't about to expire; the configuration matches the database; files
     * nothing refers to are deleted.
     */
    void reconcile();
}
