package com.arbitaja.backend.pam.core.port.in.auth;

import com.arbitaja.backend.pam.core.domain.model.UserCredentials;
import lombok.NonNull;

import java.util.Optional;

/**
 * Input port used by the authentication adapter to look up a user's credentials.
 */
public interface LoadUserCredentialsUseCase {

    /**
     * @param username the login name
     * @return the user's credentials, or empty if no user has that username
     */
    Optional<UserCredentials> loadByUsername(@NonNull String username);
}
