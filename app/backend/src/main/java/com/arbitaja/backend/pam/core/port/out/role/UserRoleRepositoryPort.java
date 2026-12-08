package com.arbitaja.backend.pam.core.port.out.role;

import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.core.domain.model.UserRole;
import lombok.NonNull;

import java.util.List;

/**
 * Output port for role assignments ({@code user_role}, UA).
 */
public interface UserRoleRepositoryPort {

    /** Saves a new assignment made by the system (the default role of a new user). */
    UserRole saveUserRole(UserRole userRole);

    /** Assigns a role to a user, globally (competitionId null) or in one competition, recording who granted it. */
    void assign(@NonNull Integer userId, @NonNull Integer roleId, Integer competitionId, Integer grantedByUserId);

    boolean hasGlobalAssignments(@NonNull Integer roleId);

    boolean hasCompetitionAssignments(@NonNull Integer roleId);

    void deleteById(@NonNull Integer assignmentId);

    List<RoleAssignment> findByUserId(@NonNull Integer userId);

    List<RoleAssignment> findByRoleId(@NonNull Integer roleId);

    /** Before deleting a user: forget them as the grantor of other users' assignments. */
    void clearGrantor(@NonNull Integer grantedByUserId);
}
