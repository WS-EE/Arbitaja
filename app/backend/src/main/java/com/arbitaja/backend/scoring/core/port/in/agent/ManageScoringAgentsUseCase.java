package com.arbitaja.backend.scoring.core.port.in.agent;

import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import lombok.Builder;
import lombok.NonNull;

import java.time.Instant;
import java.util.List;

/**
 * Registering and managing a competition's scoring agents (spec 0023). Registering creates the agent's
 * script account, its scorer role in the competition and its agent key, through PAM, in one transaction.
 */
public interface ManageScoringAgentsUseCase {

    @Builder
    record AgentCommand(String name, Boolean enabled, List<String> allowedAddresses, Integer roundIntervalSeconds,
                        Integer concurrency, List<Integer> competitorIds) {
    }

    /** A key without its secret. */
    record KeyInfo(Integer keyId, String keyPrefix, Instant createdAt, Instant expiresAt, Instant lastUsedAt,
                   Instant revokedAt) {
    }

    /** The secret is in {@code secret} once, when the key is created; never again. */
    record NewKey(Integer keyId, String keyPrefix, String secret, Instant expiresAt) {
        /** Never prints the secret. */
        @Override
        public String toString() {
            return "NewKey[keyId=" + keyId + ", keyPrefix=" + keyPrefix + ", expiresAt=" + expiresAt + "]";
        }
    }

    /** {@code competitorIds}: the competitors whose default agent it is. */
    record AgentView(ScoringAgent agent, List<KeyInfo> keys, List<Integer> competitorIds) {
    }

    record RegisteredAgent(ScoringAgent agent, NewKey key, List<Integer> competitorIds) {
    }

    List<AgentView> listAgents(@NonNull Integer competitionId);

    RegisteredAgent registerAgent(@NonNull Integer competitionId, @NonNull AgentCommand command);

    /**
     * Changes the given settings; a new name renames the agent's account too. {@code competitorIds}, when
     * given, replaces the competitors whose default agent it is.
     */
    AgentView updateAgent(@NonNull Integer competitionId, @NonNull Integer agentId, @NonNull AgentCommand command);

    /** Makes the agent the competition's default agent (spec 0030). */
    void makeDefault(@NonNull Integer competitionId, @NonNull Integer agentId);

    /** A new key; the old ones stop once the agent uses it. */
    NewKey renewKey(@NonNull Integer competitionId, @NonNull Integer agentId);

    /**
     * Refused while it has checks, is a competitor's default agent, recorded scores (disable it instead), or
     * is the default agent while others exist.
     */
    void deleteAgent(@NonNull Integer competitionId, @NonNull Integer agentId);

    /**
     * Sets a competitor's own agent (null clears it): it runs the checks that name no agent for that
     * competitor; a check's own agent still wins.
     */
    void setCompetitorAgent(@NonNull Integer competitionId, @NonNull Integer competitorId, Integer agentId);
}
