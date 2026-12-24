package com.arbitaja.backend.pam.core.port.in.agent;

import lombok.NonNull;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The accounts behind scoring agents (spec 0023, decisions/0020.*): a script user that can't log in, the
 * {@code scorer} role in one competition, and API keys of kind {@code agent} limited to it. They belong to
 * PAM, so they follow its rules: the escalation rule (the actor must be able to give {@code scorer} in the
 * competition), separation of duties and the audit trail. The scoring module calls this through its
 * {@code out/security} gateway, in its own transaction.
 */
public interface ManageAgentAccountsUseCase {

    /** The new account and its key; the secret is shown once and never stored. */
    record AgentAccount(Integer userId, String username, AgentKey key) {
    }

    record AgentKey(Integer keyId, String keyPrefix, String secret, Instant expiresAt) {
        /** Never prints the secret. */
        @Override
        public String toString() {
            return "AgentKey[keyId=" + keyId + ", keyPrefix=" + keyPrefix + ", expiresAt=" + expiresAt + "]";
        }
    }

    /** A key of an agent's account, without its secret, for the agents list. */
    record AgentKeyInfo(Integer keyId, String keyPrefix, Instant createdAt, Instant expiresAt, Instant lastUsedAt,
                        Instant revokedAt) {
    }

    /**
     * Creates the account {@code agent-<competitionId>-<agentName>} with the scorer role in the competition and
     * an agent key that expires at {@code keyExpiresAt}, or at the latest allowed lifetime if that is later.
     */
    AgentAccount createAccount(@NonNull Integer competitionId, @NonNull String agentName, @NonNull Instant keyExpiresAt);

    /**
     * The Server Built-in Agent's account {@code agent-<competitionId>-builtin} (spec 0042), created by the
     * backend itself: no actor and no actor checks; everything else as {@link #createAccount} (decisions/0037.*).
     * Only scoring's built-in agent service calls it.
     */
    AgentAccount createBuiltinAccount(@NonNull Integer competitionId, @NonNull Instant keyExpiresAt);

    /** Request recovery only when the managed file contains no active key for this account. */
    AgentKey renewBuiltinKey(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull Instant keyExpiresAt,
                             boolean recoverMissingKey);

    /** When {@code secret} is an active (not revoked, not expired) agent key of the account: its expiry. */
    Optional<Instant> activeKeyExpiry(@NonNull Integer userId, @NonNull String secret);

    /** A new agent key; the older ones stop once the agent uses it. */
    AgentKey renewKey(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull Instant keyExpiresAt);

    List<AgentKeyInfo> keysOf(@NonNull Integer userId);

    /**
     * Renames the account to {@code agent-<competitionId>-<agentName>} (spec 0030), with its personal data;
     * returns the new username. Its keys keep working: they point at the account, not its name.
     */
    String renameAccount(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull String agentName);

    /** Removes the account with its keys and roles; the caller has checked it recorded no scores. */
    void deleteAccount(@NonNull Integer userId);
}
