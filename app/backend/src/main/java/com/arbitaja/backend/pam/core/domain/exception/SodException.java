package com.arbitaja.backend.pam.core.domain.exception;

import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import org.springframework.http.HttpStatus;

import java.util.Collection;
import java.util.List;

/** A change or a session would break a separation-of-duties set, or the set itself is invalid (spec 0005 phase 6). */
public class SodException extends DomainException {

    private SodException(String message, HttpStatus status) {
        super(message, status);
    }

    private static String names(Collection<RoleRef> roles) {
        return String.join(", ", roles.stream().map(RoleRef::name).toList());
    }

    public static SodException staticBreach(String username, String constraintName, int cardinality, List<RoleRef> roles) {
        return new SodException("User '" + username + "' would hold " + names(roles) + ", but separation-of-duties set '"
            + constraintName + "' allows fewer than " + cardinality + " of its roles per user", HttpStatus.CONFLICT);
    }

    public static SodException dynamicBreach(String constraintName, int cardinality, List<RoleRef> roles) {
        return new SodException("You can't have " + names(roles) + " active at once: separation-of-duties set '"
            + constraintName + "' allows fewer than " + cardinality + " of its roles in one session", HttpStatus.CONFLICT);
    }

    public static SodException automaticBreach(String username, String constraintName, List<RoleRef> roles) {
        return new SodException("User '" + username + "' would automatically activate " + names(roles)
            + ". This exceeds the limit of dynamic set '" + constraintName
            + "'. Change the role assignments or inheritance first.", HttpStatus.CONFLICT);
    }

    public static SodException brokenByUsers(String constraintName, Collection<String> usernames) {
        return new SodException("Separation-of-duties set '" + constraintName + "' is already broken by "
            + String.join(", ", usernames) + ". Change their roles first.", HttpStatus.CONFLICT);
    }

    public static SodException invalidCardinality(int cardinality, int roles) {
        return new SodException("The cardinality must be at least 2 and at most the number of roles (" + roles
            + "), not " + cardinality, HttpStatus.BAD_REQUEST);
    }

    public static SodException seniorAndJuniorInDynamicSet(String senior, String junior) {
        return new SodException("A dynamic set can't hold both '" + senior + "' and '" + junior + "': '" + senior
            + "' inherits '" + junior + "', so activating it activates both", HttpStatus.BAD_REQUEST);
    }

    public static SodException duplicateName(String name) {
        return new SodException("A separation-of-duties set named '" + name + "' already exists", HttpStatus.CONFLICT);
    }

    public static SodException notInDynamicSet(String roleName) {
        return new SodException("Role '" + roleName + "' isn't in a dynamic separation-of-duties set, so it is always "
            + "active; only those roles can be switched", HttpStatus.BAD_REQUEST);
    }

    public static SodException notAssigned(String roleName) {
        return new SodException("You don't hold role '" + roleName + "'", HttpStatus.BAD_REQUEST);
    }
}
