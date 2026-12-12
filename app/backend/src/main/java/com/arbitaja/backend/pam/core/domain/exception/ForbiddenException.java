package com.arbitaja.backend.pam.core.domain.exception;

import org.springframework.http.HttpStatus;

import java.util.List;

public class ForbiddenException extends DomainException {

    public ForbiddenException(String message) {
        super(message, HttpStatus.FORBIDDEN);
    }

    public static ForbiddenException notAuthorizedToModifyUser() {
        return new ForbiddenException("User not authorized to change another user");
    }

    public static ForbiddenException escalation(String what, List<String> missingKeys) {
        return new ForbiddenException("You can't " + what + ": it gives permissions you don't hold yourself ("
            + String.join(", ", missingKeys) + ")");
    }

    /** Spec 0016: changing another user's account needs every permission they hold. */
    public static ForbiddenException outranked(String what, String username, List<String> missingKeys) {
        return new ForbiddenException("You can't " + what + " '" + username + "': they have permissions you don't hold ("
            + String.join(", ", missingKeys) + ")");
    }

    public static ForbiddenException selfAssignment() {
        return new ForbiddenException("You can't give yourself roles. Ask another user who can assign roles.");
    }
}
