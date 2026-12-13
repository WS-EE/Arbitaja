package com.arbitaja.backend.pam.core.domain.model;

import lombok.NonNull;

import java.util.Set;

/**
 * What authentication needs to know about a user: the login name, the stored (bcrypt)
 * password hash, whether password login is allowed, and the keys of the permissions granted
 * through the user's roles.
 */
public record UserCredentials(
    @NonNull String username,
    @NonNull String passwordHash,
    boolean loginEnabled,
    @NonNull Set<String> permissionKeys
) {
    public UserCredentials {
        permissionKeys = Set.copyOf(permissionKeys);
    }

    /** Never prints the password hash. */
    @Override
    public String toString() {
        return "UserCredentials[username=" + username + ", loginEnabled=" + loginEnabled
            + ", permissionKeys=" + permissionKeys + "]";
    }
}
