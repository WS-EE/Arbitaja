package com.arbitaja.backend.pam.core.application.role;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RolePermission;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RolePermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageRolePermissionsServiceTest {

    @Mock
    private RoleRepositoryPort roleRepository;

    @Mock
    private PermissionRepositoryPort permissionRepository;

    @Mock
    private RolePermissionRepositoryPort rolePermissionRepository;

    @Mock
    private CurrentActor currentActor;

    @Mock
    private AuditTrail auditTrail;

    private ManageRolePermissionsService manageRolePermissionsService;

    @BeforeEach
    void setUp() {
        AccessAdministrationRules rules = new AccessAdministrationRules(permissionRepository,
                new com.arbitaja.backend.pam.core.application.permission.EffectivePermissions(permissionRepository,
                    org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort.class)));
        RoleGrants grants = new RoleGrants(permissionRepository, rolePermissionRepository, currentActor, rules, auditTrail);
        manageRolePermissionsService = new ManageRolePermissionsService(roleRepository, rolePermissionRepository, grants, rules);
    }

    @Test
    void overwriteRolePermissionsRemovesMissingAndAddsNewOnes() {
        Permission permission1 = Permission.builder().id(1).name("p1").key("P1").build();
        Permission permission2 = Permission.builder().id(2).name("p2").key("P2").build();
        Permission permission3 = Permission.builder().id(3).name("p3").key("P3").build();

        Role role = Role.builder().id(99).name("manager").build();
        RolePermission rp1 = RolePermission.builder().id(11).permission(permission1).role(role).build();
        RolePermission rp2 = RolePermission.builder().id(12).permission(permission2).role(role).build();

        Role refreshedRole = Role.builder().id(99).name("manager").build();
        RolePermission rp3 = RolePermission.builder().id(13).permission(permission3).role(refreshedRole).build();
        refreshedRole.setRolePermissions(new LinkedHashSet<>(List.of(rp2, rp3)));

        when(roleRepository.findById(99))
            .thenReturn(Optional.of(role))
            .thenReturn(Optional.of(refreshedRole));
        when(rolePermissionRepository.findByRoleId(99)).thenReturn(List.of(rp1, rp2));
        when(permissionRepository.findById(3)).thenReturn(Optional.of(permission3));
        when(rolePermissionRepository.save(any(RolePermission.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(currentActor.require()).thenReturn(new CurrentActor.Actor(1, "admin"));
        when(permissionRepository.findEffectivePermissionKeys(1, null)).thenReturn(Set.of("P3"));
        when(permissionRepository.countUsersHoldingAll(AccessAdministrationRules.LOCK_OUT_KEYS)).thenReturn(1L);

        Role result = manageRolePermissionsService.overwriteRolePermissions(99, List.of(2, 3));

        Set<Integer> resultingPermissionIds = result.getRolePermissions().stream()
            .map(rp -> rp.getPermission().getId())
            .collect(java.util.stream.Collectors.toSet());

        assertEquals(Set.of(2, 3), resultingPermissionIds);
        verify(rolePermissionRepository).deleteByIds(List.of(11));
        verify(rolePermissionRepository).save(any(RolePermission.class));
    }

    @Test
    void refusesRevokingWhenNobodyCouldAssignAndManageRolesAfterwards() {
        Role role = Role.builder().id(2).name("admin").build();
        Permission assign = Permission.builder().id(7).name("Assign roles").key("ASSIGN_ROLES").build();
        when(roleRepository.findById(2)).thenReturn(Optional.of(role));
        when(rolePermissionRepository.findByRoleId(2))
            .thenReturn(List.of(RolePermission.builder().id(20).permission(assign).role(role).build()));
        when(permissionRepository.countUsersHoldingAll(AccessAdministrationRules.LOCK_OUT_KEYS)).thenReturn(0L);

        assertThrows(EntityInUseException.class,
            () -> manageRolePermissionsService.overwriteRolePermissions(2, List.of()));
    }

    @Test
    void overwriteRolePermissionsThrowsWhenRoleDoesNotExist() {
        when(roleRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () ->
            manageRolePermissionsService.overwriteRolePermissions(404, List.of(1, 2))
        );
    }
}


