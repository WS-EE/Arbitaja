package com.arbitaja.backend.scoring.core.port.in.agent;

import lombok.NonNull;

/**
 * Who calls the agent API: the agent key's user and competition, the client address as seen behind the
 * proxies, and the agent's version from its {@code User-Agent}.
 */
public record AgentRequest(@NonNull Integer userId, @NonNull String username, @NonNull Integer competitionId,
                           String clientAddress, String agentVersion) {
}
