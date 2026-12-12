package com.arbitaja.backend.pam.core.port.in.apikey;

import com.arbitaja.backend.pam.core.domain.enums.ApiKeyState;
import com.arbitaja.backend.pam.core.domain.model.ApiKey;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySecret;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySettings;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;

/**
 * Personal API keys: the current user's own ("me"), and any user's for admins with
 * MANAGE_API_KEYS (the controller checks that key).
 */
public interface ManageApiKeysUseCase {

    /**
     * @param name          what the key is for
     * @param competitionId limit the key to one competition, or {@code null}
     * @param expiresAt     the expiry, or {@code null} for the default lifetime
     */
    record CreateApiKeyCommand(String name, Integer competitionId, Instant expiresAt) {
    }

    /** The new key, and its secret: shown once, never stored. */
    record CreatedApiKey(ApiKey key, ApiKeySecret secret) {
    }

    ApiKeySettings settings();

    List<ApiKey> listOwnKeys();

    CreatedApiKey createOwnKey(CreateApiKeyCommand command);

    void revokeOwnKey(Integer keyId);

    List<ApiKey> listKeys(Integer userId);

    CreatedApiKey createKey(Integer userId, CreateApiKeyCommand command);

    void revokeKey(Integer userId, Integer keyId);

    Page<ApiKey> listAllKeys(Integer ownerUserId, Integer competitionId, ApiKeyState state, Pageable pageable);
}
