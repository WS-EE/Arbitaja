package com.arbitaja.backend.pam.core.port.in.user;

import com.arbitaja.backend.pam.core.domain.model.User;
import jakarta.transaction.Transactional;
import lombok.NonNull;

import java.util.List;

/**
 * Input port for managing roles assigned to users (AssignUser, DeassignUser).
 */
public interface ManageUserRolesUseCase {

    /**
     * Overwrite all role assignments of a user.
     *
     * @param userId      The user ID
     * @param assignments every assignment the user should have afterwards: a role, globally or in one competition
     * @return Updated user with synchronized roles
     */
    @Transactional
    User overwriteUserRoles(Integer userId, List<Assignment> assignments);

    /**
     * Add one assignment, keeping the others (for example "make this person the organiser" of a
     * competition). Does nothing if the user already has it.
     */
    @Transactional
    User addAssignment(Integer userId, Assignment assignment);

    /** A role, globally ({@code competitionId} null) or limited to one competition. */
    record Assignment(@NonNull Integer roleId, Integer competitionId) {

        public static Assignment global(Integer roleId) {
            return new Assignment(roleId, null);
        }
    }
}
