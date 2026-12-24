package com.arbitaja.backend.scoring.core.port.out.agent;

import lombok.NonNull;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The account behind an agent (spec 0023): a script user with the scorer role in the competition and agent
 * keys. PAM owns them and applies its rules (escalation, separation of duties, audit), in this transaction.
 */
public interface AgentAccountPort {

    record Account(Integer userId, String username, Key key) {
    }

    record Key(Integer keyId, String keyPrefix, String secret, Instant expiresAt) {
        /** Never prints the secret. */
        @Override
        public String toString() {
            return "Key[keyId=" + keyId + ", keyPrefix=" + keyPrefix + ", expiresAt=" + expiresAt + "]";
        }
    }

    record KeyInfo(Integer keyId, String keyPrefix, Instant createdAt, Instant expiresAt, Instant lastUsedAt,
                   Instant revokedAt) {
    }

    Account create(@NonNull Integer competitionId, @NonNull String agentName, @NonNull Instant keyExpiresAt);

    /** The built-in agent's account, created by the backend itself without an actor (spec 0042). */
    Account createBuiltin(@NonNull Integer competitionId, @NonNull Instant keyExpiresAt);

    /** Request recovery only when the managed file contains no active key for this account. */
    Key renewBuiltinKey(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull Instant keyExpiresAt,
                        boolean recoverMissingKey);

    /** When {@code secret} is an active agent key of the account: its expiry. */
    Optional<Instant> activeKeyExpiry(@NonNull Integer userId, @NonNull String secret);

    Key renewKey(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull Instant keyExpiresAt);

    List<KeyInfo> keysOf(@NonNull Integer userId);

    /** Renames the account to {@code agent-<competitionId>-<agentName>} and returns the new username. */
    String rename(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull String agentName);

    void delete(@NonNull Integer userId);
}
