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

    public static EntityInUseException systemRoleDelete(String roleName) {
        return new EntityInUseException(
            "Role '" + roleName + "' is a system role and cannot be deleted"
        );
    }

    public static EntityInUseException systemRoleRename(String roleName) {
        return new EntityInUseException(
            "Role '" + roleName + "' is a system role and cannot be renamed"
        );
    }

    public static EntityInUseException roleInherited(String roleName, java.util.List<String> seniorNames) {
        return new EntityInUseException("Role '" + roleName + "' is inherited by " + String.join(", ", seniorNames)
            + ". Remove it from their inherited roles before deleting it.");
    }

    public static EntityInUseException roleInSodSet(String roleName, java.util.List<String> setNames) {
        return new EntityInUseException("Role '" + roleName + "' is in separation-of-duties sets " + String.join(", ", setNames)
            + ". Remove it from them before deleting the role.");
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

    public static EntityInUseException userOrganizesDeletedCompetition(String username, String competitionName,
                                                                        String purgeDay) {
        return new EntityInUseException(
            "User '" + username + "' is the organizer of the deleted competition '" + competitionName
                + "'. It is removed by the purge on " + purgeDay + ", or restore it and choose another organizer."
        );
    }

    public static EntityInUseException agentAccountDelete(String username, String agentName, String competitionName) {
        return new EntityInUseException(agentAccount(username, agentName, competitionName)
            + " Delete the agent on the competition admin page instead.");
    }

    public static EntityInUseException agentAccountRename(String username, String agentName, String competitionName) {
        return new EntityInUseException(agentAccount(username, agentName, competitionName) + " Rename the agent instead.");
    }

    public static EntityInUseException agentCredentials() {
        return new EntityInUseException("A scoring agent account can use only agent keys.");
    }

    private static String agentAccount(String username, String agentName, String competitionName) {
        return "User '" + username + "' is the account of scoring agent '" + agentName + "' in competition '"
            + competitionName + "'.";
    }

    public static EntityInUseException userRecordedScores(String username) {
        return new EntityInUseException(
            "User '" + username + "' has recorded scores and cannot be deleted"
        );
    }

    /** Spec 0038: your own email makes you an unlinked competitor, so changing it would lift the conflict of interest. */
    public static EntityInUseException ownEmailIsCompetitors(String competitorName, String competitionName) {
        return new EntityInUseException("Your email is the email of competitor '" + competitorName + "' in '"
            + competitionName + "'. Ask someone who manages competitors to link you to the competitor, or someone"
            + " who manages users to change your email.");
    }

    public static EntityInUseException lockOut() {
        return new EntityInUseException(
            "This change would leave no user who can both assign roles and manage roles (ASSIGN_ROLES and MANAGE_ROLES)."
                + " Give another user those permissions first."
        );
    }
}
