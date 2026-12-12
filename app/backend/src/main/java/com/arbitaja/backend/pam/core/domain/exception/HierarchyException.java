package com.arbitaja.backend.pam.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * A change to the role hierarchy that would break it (spec 0005 phase 5): a self-link, a cycle,
 * or a pair the hierarchy already implies.
 */
public class HierarchyException extends DomainException {

    private HierarchyException(String message, HttpStatus status) {
        super(message, status);
    }

    public static HierarchyException selfLink(String roleName) {
        return new HierarchyException("Role '" + roleName + "' can't inherit itself", HttpStatus.BAD_REQUEST);
    }

    public static HierarchyException cycle(String seniorName, String juniorName) {
        return new HierarchyException("Role '" + seniorName + "' can't inherit '" + juniorName + "': '"
            + juniorName + "' already inherits '" + seniorName + "', so this would create a cycle", HttpStatus.CONFLICT);
    }

    public static HierarchyException redundant(String seniorName, String juniorName) {
        return new HierarchyException("Role '" + seniorName + "' already inherits '" + juniorName
            + "' through another role", HttpStatus.CONFLICT);
    }
}
