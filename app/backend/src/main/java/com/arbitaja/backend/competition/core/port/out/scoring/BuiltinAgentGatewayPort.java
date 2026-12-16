package com.arbitaja.backend.competition.core.port.out.scoring;

import lombok.NonNull;

/**
 * Gives a new competition the Server Built-in Agent (spec 0042), in the transaction that creates it. Does
 * nothing when the built-in agent is off.
 */
public interface BuiltinAgentGatewayPort {

    void ensureFor(@NonNull Integer competitionId);
}
