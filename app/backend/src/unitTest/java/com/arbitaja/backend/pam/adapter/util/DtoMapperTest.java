package com.arbitaja.backend.pam.adapter.util;

import com.arbitaja.backend.pam.adapter.in.web.user.dto.response.UserProfileResponse;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.domain.model.PersonalData;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RolePermission;
import com.arbitaja.backend.pam.core.domain.model.School;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.domain.model.UserRole;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DtoMapperTest {

    @Test
    void toUserProfileResponseReturnsNullForNullUser() {
        assertNull(DtoMapper.toUserProfileResponse(null, java.util.Set.of()));
    }

    @Test
    void toUserProfileResponseMapsRolesPermissionsAndPersonalData() {
        User user = User.builder()
            .id(7)
            .username("alice")
            .saltedPassword("hash")
            .personalData(PersonalData.builder()
                .id(1)
                .fullName("Alice")
                .email("alice@example.com")
                .school(School.builder().id(3).name("Test School").build())
                .build())
            .build();

        Role role = Role.builder().id(10).name("manager").build();
        role.getRolePermissions().add(RolePermission.builder()
            .role(role)
            .permission(Permission.builder().id(2).name("View users").key("VIEW_USERS").build())
            .build());
        role.getRolePermissions().add(RolePermission.builder()
            .role(role)
            .permission(Permission.builder().id(3).name("Unknown").key("NOT_A_PERMISSION").build())
            .build());
        user.getUserRoles().add(UserRole.builder().user(user).role(role).build());

        // The keys come from the caller (the user's global effective keys), not from the roles.
        UserProfileResponse response = DtoMapper.toUserProfileResponse(user,
            java.util.Set.of("VIEW_USERS", "VIEW_ROLES", "NOT_A_PERMISSION"));
        assertEquals(1, DtoMapper.toUserProfileResponse(withSecondAssignment(user, role), java.util.Set.of()).getRoles().size());

        assertEquals(7, response.getId());
        assertEquals("alice", response.getUsername());
        assertEquals("Alice", response.getPersonalData().getFullName());
        assertEquals(3, response.getPersonalData().getSchool().getId());
        assertEquals(1, response.getRoles().size());
        assertEquals(java.util.Set.of(PermissionCode.VIEW_USERS, PermissionCode.VIEW_ROLES), response.getPermissions());
    }

    /** A second assignment of the same role (another competition) must not list the role twice. */
    private static User withSecondAssignment(User user, Role role) {
        User copy = User.builder().id(user.getId()).username(user.getUsername()).saltedPassword("hash").build();
        copy.getUserRoles().add(UserRole.builder().id(1).user(copy).role(role).build());
        copy.getUserRoles().add(UserRole.builder().id(2).user(copy).role(Role.builder().id(10).name("manager").build()).build());
        return copy;
    }
}
