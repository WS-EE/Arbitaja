package com.arbitaja.backend.pam.core.port.in.apikey;

import com.arbitaja.backend.pam.core.domain.model.ApiKeyPrincipal;

import java.util.Optional;

/**
 * Checks the secret of a personal API key: empty for an unknown, revoked or expired key.
 */
public interface AuthenticateApiKeyUseCase {

    Optional<ApiKeyPrincipal> authenticate(String secret);
}
