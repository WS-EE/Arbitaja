package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.domain.exception.DuplicateEntityException;
import com.arbitaja.backend.pam.core.port.out.user.SignupUserRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.NonNull;

/**
 * The one username check (spec 0036): a name is taken when a user or a pending signup has it,
 * so a signup can't be stranded by a user created with its name in the meantime.
 */
public final class Usernames {

    private Usernames() {
    }

    /**
     * @param ownSignupId the signup being approved, whose own row doesn't count; null otherwise
     * @throws DuplicateEntityException when a user or another pending signup has the name
     */
    public static void assertFree(@NonNull UserRepositoryPort users, @NonNull SignupUserRepositoryPort signups,
                                  @NonNull String username, Integer ownSignupId) {
        boolean signupHasIt = signups.findByUsername(username)
            .filter(signup -> ownSignupId == null || !ownSignupId.equals(signup.getId()))
            .isPresent();
        if (signupHasIt || users.existsByUsername(username)) {
            throw DuplicateEntityException.userWithUsername(username);
        }
    }
}
