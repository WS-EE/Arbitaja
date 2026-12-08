package com.arbitaja.backend.pam.core.domain.exception;

import org.springframework.http.HttpStatus;

import java.util.Collection;

/**
 * A role assignment or a role's permissions don't fit the role's scope, or the conflict-of-interest
 * rule refuses an assignment (spec 0005 phase 4).
 */
public class ScopeException extends DomainException {

    private ScopeException(String message, HttpStatus status) {
        super(message, status);
    }

    public static ScopeException onlyGlobal(String roleName) {
        return new ScopeException("Role '" + roleName + "' can only be assigned globally, not in one competition",
            HttpStatus.BAD_REQUEST);
    }

    public static ScopeException onlyInCompetition(String roleName) {
        return new ScopeException("Role '" + roleName + "' can only be assigned in a competition: choose one",
            HttpStatus.BAD_REQUEST);
    }

    public static ScopeException notScopable(String roleName, Collection<String> keys) {
        return new ScopeException("Role '" + roleName + "' can only be assigned in a competition, so it can't hold "
            + "permissions that work only globally: " + String.join(", ", keys), HttpStatus.BAD_REQUEST);
    }

    public static ScopeException scopeChangeBlocked(String roleName, String reason) {
        return new ScopeException("Role '" + roleName + "' can't change its scope: " + reason, HttpStatus.CONFLICT);
    }

    public static ScopeException competitorInCompetition(String username, String competitionName) {
        return new ScopeException("User '" + username + "' competes in '" + competitionName
            + "', so they can't hold a role in that competition", HttpStatus.CONFLICT);
    }
}
