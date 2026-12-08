package com.arbitaja.backend.competition.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * No one is logged in, on an endpoint that needs a permission: 401, as decisions/0005.* requires.
 */
public class AuthenticationRequiredException extends DomainException {

    public AuthenticationRequiredException() {
        super("Authentication required", HttpStatus.UNAUTHORIZED);
    }
}
