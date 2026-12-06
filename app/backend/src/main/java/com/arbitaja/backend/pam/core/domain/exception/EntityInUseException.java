package com.arbitaja.backend.pam.core.domain.exception;

import org.springframework.http.HttpStatus;

import java.util.List;

/**
 * Thrown when an entity cannot be removed because other data still depends on it.
 */
public class EntityInUseException extends DomainException {

    public EntityInUseException(String message) {
        super(message, HttpStatus.CONFLICT);
    }

    public static EntityInUseException defaultRole(String roleName) {
        return new EntityInUseException(
            "Role '" + roleName + "' is given to every new user and cannot be deleted"
        );
    }

    public static EntityInUseException roleAssigned(String roleName, long users) {
        return new EntityInUseException(
            "Role '" + roleName + "' is assigned to " + users + (users == 1 ? " user" : " users")
                + ". Remove it from them before deleting the role."
        );
    }

    public static EntityInUseException userOrganizesCompetitions(String username, List<String> competitionNames) {
        return new EntityInUseException(
            "User '" + username + "' is the organizer of " + String.join(", ", competitionNames)
                + ". Choose another organizer for those competitions before deleting the user."
        );
    }

    public static EntityInUseException userRecordedScores(String username) {
        return new EntityInUseException(
            "User '" + username + "' has recorded scores and cannot be deleted"
        );
    }
}
