package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.application.permission.EffectivePermissions;
import com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.enums.RoleScope;
import com.arbitaja.backend.pam.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.exception.ScopeException;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.user.ManageUserRolesUseCase.Assignment;
import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageUserRolesServiceTest {

    private static final CurrentActor.Actor ADMIN = new CurrentActor.Actor(1, "admin");

    @Mock
    private UserRepositoryPort userRepository;
    @Mock
    private RoleRepositoryPort roleRepository;
    @Mock
    private UserRoleRepositoryPort userRoleRepository;
    @Mock
    private PermissionRepositoryPort permissionRepository;
    @Mock
    private CompetitionScopePort competitionScope;
    @Mock
    private CurrentActor currentActor;
    @Mock
    private AuditTrail auditTrail;
    @Mock
    private SeparationOfDuties separationOfDuties;

    private ManageUserRolesService service;

    private final User alice = User.builder().id(5).username("alice").saltedPassword("hash").build();
    private final Role viewer = Role.builder().id(3).name("viewer").build();
    private final Role judge = Role.builder().id(4).name("judge").assignableScope(RoleScope.COMPETITION).build();

    @BeforeEach
    void setUp() {
        service = new ManageUserRolesService(userRepository, roleRepository, userRoleRepository, permissionRepository,
            competitionScope, currentActor,
            new AccessAdministrationRules(permissionRepository, new EffectivePermissions(permissionRepository, competitionScope)),
            auditTrail, separationOfDuties);
    }

    @Test
    void assignsRoleWhoseKeysTheActorHoldsAndRecordsGrantor() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of());
        when(roleRepository.findById(3)).thenReturn(Optional.of(viewer));
        when(permissionRepository.findEffectiveKeysOfRole(3)).thenReturn(Set.of("VIEW_UNPUBLISHED_RESULTS"));
        when(permissionRepository.findEffectivePermissionKeys(1, null))
            .thenReturn(Set.of("VIEW_UNPUBLISHED_RESULTS", "ASSIGN_ROLES"));

        User result = service.overwriteUserRoles(5, List.of(Assignment.global(3)));

        var order = inOrder(separationOfDuties, permissionRepository, userRoleRepository);
        order.verify(separationOfDuties).lockForAssignment();
        order.verify(permissionRepository).findEffectiveKeysOfRole(3);
        order.verify(userRoleRepository).assign(5, 3, null, 1);
        order.verify(separationOfDuties).assertAssignmentsAllowed(5);
        ArgumentCaptor<AuditEvent.AuditEventBuilder> event = ArgumentCaptor.forClass(AuditEvent.AuditEventBuilder.class);
        verify(auditTrail).record(event.capture());
        assertEquals(AuditAction.ROLE_ASSIGNED, event.getValue().build().getAction());
        assertEquals(alice, result);
        verify(permissionRepository, never()).countUsersHoldingAll(any());
    }

    @Test
    void assignsACompetitionRoleWithTheActorsKeysInThatCompetition() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of());
        when(roleRepository.findById(4)).thenReturn(Optional.of(judge));
        when(competitionScope.findCompetitionName(12)).thenReturn(Optional.of("Final"));
        when(permissionRepository.findScopableKeysOfRole(4)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));
        when(permissionRepository.findEffectivePermissionKeys(1, 12)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));

        service.overwriteUserRoles(5, List.of(new Assignment(4, 12)));

        verify(userRoleRepository).assign(5, 4, 12, 1);
        ArgumentCaptor<AuditEvent.AuditEventBuilder> event = ArgumentCaptor.forClass(AuditEvent.AuditEventBuilder.class);
        verify(auditTrail).record(event.capture());
        assertEquals(12, event.getValue().build().getCompetitionId());
    }

    @Test
    void refusesACompetitionRoleWithoutACompetition() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of());
        when(roleRepository.findById(4)).thenReturn(Optional.of(judge));

        ScopeException e = assertThrows(ScopeException.class, () -> service.overwriteUserRoles(5, List.of(Assignment.global(4))));

        assertEquals(HttpStatus.BAD_REQUEST, e.getStatus());
    }

    @Test
    void refusesAGlobalRoleInACompetition() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of());
        when(roleRepository.findById(3)).thenReturn(Optional.of(viewer));

        assertThrows(ScopeException.class, () -> service.overwriteUserRoles(5, List.of(new Assignment(3, 12))));
    }

    @Test
    void refusesARoleInACompetitionTheUserCompetesIn() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of());
        when(roleRepository.findById(4)).thenReturn(Optional.of(judge));
        when(competitionScope.findCompetitionName(12)).thenReturn(Optional.of("Final"));
        when(competitionScope.isCompetitorIn(5, 12)).thenReturn(true);

        ScopeException e = assertThrows(ScopeException.class, () -> service.overwriteUserRoles(5, List.of(new Assignment(4, 12))));

        assertEquals(HttpStatus.CONFLICT, e.getStatus());
        verify(userRoleRepository, never()).assign(anyInt(), anyInt(), any(), any());
    }

    @Test
    void refusesUnknownCompetition() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of());
        when(roleRepository.findById(4)).thenReturn(Optional.of(judge));
        when(competitionScope.findCompetitionName(99)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.overwriteUserRoles(5, List.of(new Assignment(4, 99))));
    }

    @Test
    void refusesRoleWithKeysTheActorLacks() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of());
        when(roleRepository.findById(3)).thenReturn(Optional.of(viewer));
        when(permissionRepository.findEffectiveKeysOfRole(3)).thenReturn(Set.of("MANAGE_USERS", "VIEW_USERS"));
        when(permissionRepository.findEffectivePermissionKeys(1, null)).thenReturn(Set.of("VIEW_USERS"));

        ForbiddenException e = assertThrows(ForbiddenException.class,
            () -> service.overwriteUserRoles(5, List.of(Assignment.global(3))));

        assertTrue(e.getMessage().contains("MANAGE_USERS"));
        verify(userRoleRepository, never()).assign(anyInt(), anyInt(), any(), any());
    }

    @Test
    void refusesAssigningRolesToYourself() {
        when(currentActor.require()).thenReturn(new CurrentActor.Actor(5, "alice"));
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of());
        when(roleRepository.findById(3)).thenReturn(Optional.of(viewer));

        assertThrows(ForbiddenException.class, () -> service.overwriteUserRoles(5, List.of(Assignment.global(3))));
        verify(userRoleRepository, never()).assign(anyInt(), anyInt(), any(), any());
    }

    @Test
    void allowsRemovingYourOwnRole() {
        when(currentActor.require()).thenReturn(new CurrentActor.Actor(5, "alice"));
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of(assignment(70, 3, "viewer", null)));
        when(permissionRepository.countUsersHoldingAll(AccessAdministrationRules.LOCK_OUT_KEYS)).thenReturn(1L);

        service.overwriteUserRoles(5, List.of());

        verify(userRoleRepository).deleteById(70);
    }

    @Test
    void refusesRemovingTheLastUserWhoCanAssignAndManageRoles() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of(assignment(70, 2, "admin", null)));
        when(permissionRepository.countUsersHoldingAll(AccessAdministrationRules.LOCK_OUT_KEYS)).thenReturn(0L);

        assertThrows(EntityInUseException.class, () -> service.overwriteUserRoles(5, List.of()));
    }

    @Test
    void refusesRemovingAnotherUsersRoleWhoseKeysTheActorLacks() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of(assignment(70, 2, "admin", null)));
        when(permissionRepository.findEffectiveKeysOfRole(2)).thenReturn(Set.of("ASSIGN_ROLES", "MANAGE_USERS"));
        when(permissionRepository.findEffectivePermissionKeys(1, null)).thenReturn(Set.of("ASSIGN_ROLES"));

        ForbiddenException e = assertThrows(ForbiddenException.class, () -> service.overwriteUserRoles(5, List.of()));

        assertEquals("You can't remove role 'admin' from 'alice': it gives permissions you don't hold yourself"
            + " (MANAGE_USERS)", e.getMessage());
        verify(userRoleRepository, never()).deleteById(anyInt());
        verify(auditTrail, never()).record(any());
    }

    @Test
    void removesAnotherUsersCompetitionRoleWhenTheActorHoldsItsKeysThere() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of(assignment(70, 4, "judge", 12)));
        when(permissionRepository.findScopableKeysOfRole(4)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));
        when(permissionRepository.findEffectivePermissionKeys(1, 12)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));
        when(permissionRepository.countUsersHoldingAll(AccessAdministrationRules.LOCK_OUT_KEYS)).thenReturn(1L);

        service.overwriteUserRoles(5, List.of());

        verify(userRoleRepository).deleteById(70);
        verify(permissionRepository, never()).findEffectiveKeysOfRole(anyInt());
    }

    @Test
    void keepsExistingAssignmentsWithoutChecks() {
        when(currentActor.require()).thenReturn(new CurrentActor.Actor(5, "alice"));
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of(assignment(70, 4, "judge", 12)));

        service.overwriteUserRoles(5, List.of(new Assignment(4, 12)));

        verify(userRoleRepository, never()).deleteById(anyInt());
        verify(userRoleRepository, never()).assign(anyInt(), anyInt(), any(), any());
    }

    @Test
    void theSameRoleInAnotherCompetitionIsANewAssignment() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of(assignment(70, 4, "judge", 12)));
        when(roleRepository.findById(4)).thenReturn(Optional.of(judge));
        when(competitionScope.findCompetitionName(13)).thenReturn(Optional.of("Semi-final"));
        when(permissionRepository.findScopableKeysOfRole(4)).thenReturn(Set.of());
        when(permissionRepository.findEffectivePermissionKeys(1, 13)).thenReturn(Set.of());

        service.addAssignment(5, new Assignment(4, 13));

        verify(userRoleRepository).assign(5, 4, 13, 1);
        verify(userRoleRepository, never()).deleteById(anyInt());
    }

    @Test
    void throwsWhenUserMissing() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(40)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.overwriteUserRoles(40, List.of(Assignment.global(1))));
    }

    @Test
    void throwsWhenRoleMissing() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(5)).thenReturn(Optional.of(alice));
        when(userRoleRepository.findByUserId(5)).thenReturn(List.of());
        when(roleRepository.findById(99)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.overwriteUserRoles(5, List.of(Assignment.global(99))));
    }

    private static RoleAssignment assignment(int id, int roleId, String roleName, Integer competitionId) {
        return new RoleAssignment(id, 5, "alice", roleId, roleName, null, null, null, competitionId,
            competitionId == null ? null : "Final");
    }
}
