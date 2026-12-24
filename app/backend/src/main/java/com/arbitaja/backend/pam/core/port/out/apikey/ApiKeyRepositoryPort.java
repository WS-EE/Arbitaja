package com.arbitaja.backend.pam.core.port.out.apikey;

import com.arbitaja.backend.pam.core.domain.enums.ApiKeyState;
import com.arbitaja.backend.pam.core.domain.model.ApiKey;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Output port for personal API keys ({@code api_key}).
 */
public interface ApiKeyRepositoryPort {

    /** Stores a new key with the hash of its secret. */
    ApiKey create(@NonNull ApiKey key, @NonNull String keyHash);

    Optional<ApiKey> findById(@NonNull Integer id);

    Optional<ApiKey> findByHash(@NonNull String keyHash);

    /** A user's keys, newest first, revoked and expired ones included. */
    List<ApiKey> findByUserId(@NonNull Integer userId);

    /** Serialize key creation for the same owner until this transaction ends. */
    long countActiveForUpdate(@NonNull Integer userId, @NonNull Instant now);

    void revoke(@NonNull Integer id, @NonNull Instant at);

    /** Sets {@code last_used_at}, at most once a minute per key. */
    /** Revokes the user's agent keys older than the one kept (spec 0023 renewal). */
    void revokeOtherAgentKeys(@NonNull Integer userId, @NonNull Integer keptKeyId, @NonNull Instant at);

    void markUsed(@NonNull Integer id, @NonNull Instant at);

    /** Every filter is optional. */
    Page<ApiKey> findPaged(Integer ownerUserId, Integer competitionId, ApiKeyState state, @NonNull Instant now,
                           Pageable pageable);

    /** Before deleting a user: their keys go (credentials, not history), and they stop being a creator. */
    void deleteKeysOfUser(@NonNull Integer userId);

    /** The competition's name, if it exists. */
    Optional<String> findCompetitionName(@NonNull Integer competitionId);
}
