package com.arbitaja.backend.pam.adapter.util;

import com.arbitaja.backend.pam.adapter.in.web.role.dto.response.RoleResponse;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.response.UserProfileResponse;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.response.RoleAssignmentResponse;
import com.arbitaja.backend.pam.core.domain.model.RolePermission;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.domain.model.UserRole;
import lombok.extern.log4j.Log4j2;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Log4j2
public class DtoMapper {

    /**
     * @param permissionKeys the user's global effective keys (GetUserUseCase.globalPermissionKeys):
     *                       the roles' own keys would miss inherited ones and add competition roles' keys
     */
    public static UserProfileResponse toUserProfileResponse(User user, Set<String> permissionKeys) {
        if (user == null) {
            return null;
        }

        // Every role the user holds, globally or in a competition, once each.
        List<RoleResponse> roles = user.getUserRoles().stream()
            .map(UserRole::getRole)
            .collect(Collectors.toMap(Role::getId, role -> role, (a, b) -> a, java.util.TreeMap::new))
            .values().stream()
            .map(DtoMapper::toRoleResponse)
            .toList();

        Set<PermissionCode> permissionCodes = permissionKeys.stream()
            .map(DtoMapper::toPermissionCodeOrNull)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        UserProfileResponse response = new UserProfileResponse();
        response.setId(user.getId());
        response.setUsername(user.getUsername());
        response.setLoginEnabled(user.isLoginEnabled());
        response.setRoles(roles);
        response.setPermissions(permissionCodes);
        response.setPersonalData(user.getPersonalData() != null ? new UserProfileResponse.PersonalDataResponse(
            user.getPersonalData().getId(),
            user.getPersonalData().getFullName(),
            user.getPersonalData().getEmail(),
            user.getPersonalData().getSchool() != null
                ? new UserProfileResponse.SchoolResponse(
                user.getPersonalData().getSchool().getId(),
                user.getPersonalData().getSchool().getName()
            ) : null
        ) : null);
        return response;
    }

    public static RoleResponse toRoleResponse(Role role) {
        List<PermissionCode> permissions = role.getRolePermissions() == null ? List.of() : role.getRolePermissions().stream()
            .map(RolePermission::getPermission)
            .map(permission -> toPermissionCodeOrNull(permission.getKey()))
            .filter(Objects::nonNull)
            .distinct()
            .toList();

        return new RoleResponse(
            role.getId(),
            role.getName(),
            role.getDescription(),
            role.isSystem(),
            role.getAssignableScope().dbValue(),
            permissions
        );
    }

    private static PermissionCode toPermissionCodeOrNull(String permissionKey) {
        try {
            return PermissionCode.valueOf(permissionKey);
        } catch (IllegalArgumentException e) {
            log.error("Unknown permission key: {}", permissionKey, e);
            return null;
        }
    }

    public static RoleAssignmentResponse toRoleAssignmentResponse(RoleAssignment assignment) {
        return new RoleAssignmentResponse(assignment.id(), assignment.userId(), assignment.username(),
            assignment.roleId(), assignment.roleName(), assignment.grantedByUserId(),
            assignment.grantedByUsername(), assignment.createdAt(), assignment.competitionId(),
            assignment.competitionName(), assignment.inheritedFrom());
    }
}
