package com.arbitaja.backend.pam.adapter.in.security;

import com.arbitaja.backend.common.security.ApiKeyAuthenticationToken;
import com.arbitaja.backend.pam.core.port.in.apikey.AuthenticateApiKeyUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Checks the secret of a personal API key (hash lookup, not revoked, not expired) and returns
 * the authentication of the key's user.
 */
@Component
@RequiredArgsConstructor
public class ApiKeyAuthenticationProvider implements AuthenticationProvider {

    private final AuthenticateApiKeyUseCase authenticateApiKeyUseCase;

    @Override
    public Authentication authenticate(Authentication authentication) {
        String secret = (String) authentication.getCredentials();
        return authenticateApiKeyUseCase.authenticate(secret)
            .map(p -> (Authentication) ApiKeyAuthenticationToken.authenticated(p.username(), p.keyId(), p.userId(),
                p.competitionId(), p.kind().value()))
            .orElseThrow(() -> new BadCredentialsException("Invalid API key"));
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return ApiKeyAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
