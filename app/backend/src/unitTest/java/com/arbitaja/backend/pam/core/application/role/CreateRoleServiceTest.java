package com.arbitaja.backend.pam.core.application.role;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.domain.enums.RoleScope;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.exception.ScopeException;
import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.port.in.role.CreateRoleUseCase;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RolePermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreateRoleServiceTest {

    @Mock
    private RoleRepositoryPort roleRepository;

    @Mock
    private PermissionRepositoryPort permissionRepository;

    @Mock
    private RolePermissionRepositoryPort rolePermissionRepository;

    @Mock
    private CurrentActor currentActor;

    @Mock
    private com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort userRoleRepository;

    @Mock
    private AuditTrail auditTrail;

    private CreateRoleService createRoleService;

    @BeforeEach
    void setUp() {
        RoleGrants grants = new RoleGrants(permissionRepository, rolePermissionRepository, currentActor,
            new AccessAdministrationRules(permissionRepository,
                new com.arbitaja.backend.pam.core.application.permission.EffectivePermissions(permissionRepository,
                    org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort.class))), auditTrail);
        createRoleService = new CreateRoleService(roleRepository, userRoleRepository, permissionRepository, grants, auditTrail,
            org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort.class),
            org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.sod.SodConstraintRepositoryPort.class),
            java.time.Clock.fixed(java.time.Instant.parse("2026-12-13T10:00:00Z"), java.time.ZoneOffset.UTC));
    }

    @Test
    void createRoleSavesRoleAndDistinctPermissions() {
        Role savedRole = Role.builder().id(1).name("manager").build();
        when(roleRepository.save(any(Role.class))).thenReturn(savedRole);
        when(permissionRepository.findById(3)).thenReturn(Optional.of(Permission.builder().id(3).name("View users").key("VIEW_USERS").build()));
        when(currentActor.require()).thenReturn(new CurrentActor.Actor(1, "admin"));
        when(permissionRepository.findEffectivePermissionKeys(1, null)).thenReturn(Set.of("VIEW_USERS"));

        Role result = createRoleService.createRole(new CreateRoleUseCase.RoleCommand("manager", null, List.of(3, 3)));

        assertEquals(1, result.getId());
        verify(rolePermissionRepository, times(1)).save(any());
        verify(auditTrail, times(2)).record(any());
    }

    @Test
    void createRoleRefusesPermissionsTheActorLacks() {
        when(roleRepository.save(any(Role.class))).thenReturn(Role.builder().id(1).name("manager").build());
        when(permissionRepository.findById(3)).thenReturn(Optional.of(Permission.builder().id(3).name("Manage users").key("MANAGE_USERS").build()));
        when(currentActor.require()).thenReturn(new CurrentActor.Actor(1, "organiser"));
        when(permissionRepository.findEffectivePermissionKeys(1, null)).thenReturn(Set.of("MANAGE_ROLES"));

        assertThrows(com.arbitaja.backend.pam.core.domain.exception.ForbiddenException.class,
            () -> createRoleService.createRole(new CreateRoleUseCase.RoleCommand("manager", null, List.of(3))));
        verify(rolePermissionRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void createRoleThrowsWhenPermissionMissing() {
        when(roleRepository.save(any(Role.class))).thenReturn(Role.builder().id(2).name("editor").build());
        when(permissionRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () ->
            createRoleService.createRole(new CreateRoleUseCase.RoleCommand("editor", null, List.of(99)))
        );
    }

    @Test
    void updateRoleChangesNameAndPersists() {
        Role existing = Role.builder().id(6).name("old").build();
        when(roleRepository.findById(6)).thenReturn(Optional.of(existing));
        when(roleRepository.save(existing)).thenReturn(existing);

        Role result = createRoleService.updateRole(6, new CreateRoleUseCase.RoleCommand("new", null, List.of()));

        assertEquals("new", result.getName());
        assertNotNull(result.getChangedAt());
        verify(roleRepository).save(existing);
    }

    @Test
    void updateRoleThrowsWhenMissing() {
        when(roleRepository.findById(42)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () ->
            createRoleService.updateRole(42, new CreateRoleUseCase.RoleCommand("missing", null, List.of()))
        );
    }

    @Test
    void deleteRoleDeletesUnassignedRole() {
        Role role = Role.builder().id(5).name("judge").build();
        when(roleRepository.findById(5)).thenReturn(Optional.of(role));
        when(roleRepository.countUsersWithRole(5)).thenReturn(0L);

        createRoleService.deleteRole(5);

        verify(roleRepository).delete(role);
    }

    @Test
    void deleteRoleRefusesWhenAssignedToUsers() {
        when(roleRepository.findById(5)).thenReturn(Optional.of(Role.builder().id(5).name("judge").build()));
        when(roleRepository.countUsersWithRole(5)).thenReturn(2L);

        var ex = assertThrows(com.arbitaja.backend.pam.core.domain.exception.EntityInUseException.class,
            () -> createRoleService.deleteRole(5));

        assertTrue(ex.getMessage().contains("2 users"));
        verify(roleRepository, org.mockito.Mockito.never()).delete(any());
    }

    @Test
    void deleteRoleRefusesSystemRole() {
        when(roleRepository.findById(1)).thenReturn(Optional.of(Role.builder().id(1).name("admin").system(true).build()));

        var ex = assertThrows(com.arbitaja.backend.pam.core.domain.exception.EntityInUseException.class,
            () -> createRoleService.deleteRole(1));
        assertTrue(ex.getMessage().contains("system role"));
        verify(roleRepository, org.mockito.Mockito.never()).delete(any());
    }

    @Test
    void updateRoleRefusesRenamingSystemRole() {
        when(roleRepository.findById(1)).thenReturn(Optional.of(Role.builder().id(1).name("user").system(true).build()));

        assertThrows(com.arbitaja.backend.pam.core.domain.exception.EntityInUseException.class,
            () -> createRoleService.updateRole(1, new CreateRoleUseCase.RoleCommand("member", null, List.of())));
        verify(roleRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void updateRoleAllowsChangingTheDescriptionOfSystemRole() {
        Role user = Role.builder().id(1).name("user").system(true).build();
        when(roleRepository.findById(1)).thenReturn(Optional.of(user));
        when(roleRepository.save(user)).thenReturn(user);

        Role result = createRoleService.updateRole(1, new CreateRoleUseCase.RoleCommand("user", "Everyone", List.of()));

        assertEquals("Everyone", result.getDescription());
    }

    @Test
    void createRoleRefusesDuplicateName() {
        when(roleRepository.findByName("judge")).thenReturn(Optional.of(Role.builder().id(3).name("judge").build()));

        assertThrows(com.arbitaja.backend.pam.core.domain.exception.DuplicateEntityException.class,
            () -> createRoleService.createRole(new CreateRoleUseCase.RoleCommand("judge", null, List.of())));
        verify(roleRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void createRoleRefusesNonScopablePermissionsInACompetitionOnlyRole() {
        when(roleRepository.save(any(Role.class))).thenAnswer(inv -> {
            Role role = inv.getArgument(0);
            role.setId(9);
            return role;
        });
        when(permissionRepository.findById(3)).thenReturn(Optional.of(
            Permission.builder().id(3).name("Manage users").key("MANAGE_USERS").scopable(false).build()));

        ScopeException e = assertThrows(ScopeException.class, () -> createRoleService.createRole(
            new CreateRoleUseCase.RoleCommand("referee", null, List.of(3), RoleScope.COMPETITION)));
        assertTrue(e.getMessage().contains("MANAGE_USERS"));
    }

    @Test
    void updateRoleRefusesNarrowingToCompetitionWhileAssignedGlobally() {
        Role role = Role.builder().id(6).name("helper").assignableScope(RoleScope.ANY).build();
        when(roleRepository.findById(6)).thenReturn(Optional.of(role));
        when(userRoleRepository.hasGlobalAssignments(6)).thenReturn(true);

        assertThrows(ScopeException.class, () -> createRoleService.updateRole(6,
            new CreateRoleUseCase.RoleCommand("helper", null, null, RoleScope.COMPETITION)));
    }

    @Test
    void updateRoleRefusesNarrowingToCompetitionWithGlobalOnlyPermissions() {
        Role role = Role.builder().id(6).name("helper").build();
        when(roleRepository.findById(6)).thenReturn(Optional.of(role));
        when(permissionRepository.findNonScopableKeysOfRole(6)).thenReturn(Set.of("VIEW_USERS"));

        ScopeException e = assertThrows(ScopeException.class, () -> createRoleService.updateRole(6,
            new CreateRoleUseCase.RoleCommand("helper", null, null, RoleScope.COMPETITION)));
        assertTrue(e.getMessage().contains("VIEW_USERS"));
    }

    @Test
    void updateRoleRefusesMakingAScopedRoleGlobalWhileAssignedInCompetitions() {
        Role role = Role.builder().id(6).name("judge").assignableScope(RoleScope.COMPETITION).build();
        when(roleRepository.findById(6)).thenReturn(Optional.of(role));
        when(userRoleRepository.hasCompetitionAssignments(6)).thenReturn(true);

        assertThrows(ScopeException.class, () -> createRoleService.updateRole(6,
            new CreateRoleUseCase.RoleCommand("judge", null, null, RoleScope.GLOBAL)));
    }

    @Test
    void updateRoleWidensScope() {
        Role role = Role.builder().id(6).name("judge").assignableScope(RoleScope.COMPETITION).build();
        when(roleRepository.findById(6)).thenReturn(Optional.of(role));
        when(roleRepository.save(role)).thenReturn(role);

        Role result = createRoleService.updateRole(6, new CreateRoleUseCase.RoleCommand("judge", null, null, RoleScope.ANY));

        assertEquals(RoleScope.ANY, result.getAssignableScope());
    }
}
