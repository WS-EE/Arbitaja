package com.arbitaja.backend.pam.core.application.role;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.application.permission.EffectivePermissions;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.exception.DomainException;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageRoleHierarchyServiceTest {

    private static final CurrentActor.Actor ADMIN = new CurrentActor.Actor(1, "admin");

    @Mock
    private RoleRepositoryPort roleRepository;
    @Mock
    private RoleHierarchyRepositoryPort hierarchyRepository;
    @Mock
    private PermissionRepositoryPort permissionRepository;
    @Mock
    private CurrentActor currentActor;
    @Mock
    private AuditTrail auditTrail;

    private ManageRoleHierarchyService service;

    @BeforeEach
    void setUp() {
        var rules = new AccessAdministrationRules(permissionRepository,
            new EffectivePermissions(permissionRepository, mock(CompetitionScopePort.class)));
        service = new ManageRoleHierarchyService(roleRepository, hierarchyRepository, permissionRepository,
            currentActor, rules, auditTrail, new com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties(org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.sod.SodConstraintRepositoryPort.class), org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort.class), org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort.class), org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.session.SessionRolesPort.class)));
        when(currentActor.require()).thenReturn(ADMIN);
    }

    private Role role(int id, String name) {
        Role role = Role.builder().id(id).name(name).build();
        when(roleRepository.findById(id)).thenReturn(Optional.of(role));
        return role;
    }

    @Test
    void addsAJuniorTheActorCoversAndAuditsIt() {
        role(10, "organiser");
        role(11, "judge");
        when(hierarchyRepository.findJuniors(10)).thenReturn(List.of(), List.of(new RoleRef(11, "judge")));
        when(permissionRepository.findEffectiveKeysOfRole(11)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));
        when(permissionRepository.findEffectivePermissionKeys(1, null)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));

        var result = service.setJuniors(10, List.of(11));

        var edits = inOrder(hierarchyRepository);
        edits.verify(hierarchyRepository).lockForEdit();
        edits.verify(hierarchyRepository).findJuniors(10);
        edits.verify(hierarchyRepository).add(10, 11);
        ArgumentCaptor<AuditEvent.AuditEventBuilder> event = ArgumentCaptor.forClass(AuditEvent.AuditEventBuilder.class);
        verify(auditTrail).record(event.capture());
        assertEquals(AuditAction.ROLE_INHERITANCE_ADDED, event.getValue().build().getAction());
        assertEquals(List.of(new RoleRef(11, "judge")), result.juniors());
        verify(permissionRepository, never()).countUsersHoldingAll(any());
    }

    @Test
    void refusesASelfLink() {
        role(10, "organiser");
        when(hierarchyRepository.findJuniors(10)).thenReturn(List.of());

        DomainException e = assertThrows(DomainException.class, () -> service.setJuniors(10, List.of(10)));
        assertEquals(HttpStatus.BAD_REQUEST, e.getStatus());
        verify(hierarchyRepository, never()).add(anyInt(), anyInt());
    }

    @Test
    void refusesACycle() {
        role(10, "judge");
        role(11, "organiser");
        when(hierarchyRepository.findJuniors(10)).thenReturn(List.of());
        when(hierarchyRepository.findAllBelow(11)).thenReturn(Set.of(10));

        DomainException e = assertThrows(DomainException.class, () -> service.setJuniors(10, List.of(11)));
        assertEquals(HttpStatus.CONFLICT, e.getStatus());
        verify(hierarchyRepository, never()).add(anyInt(), anyInt());
    }

    @Test
    void refusesAPairTheHierarchyAlreadyImplies() {
        role(10, "admin");
        role(12, "user");
        when(hierarchyRepository.findJuniors(10)).thenReturn(List.of(new RoleRef(11, "organiser")));
        when(hierarchyRepository.findAllBelow(12)).thenReturn(Set.of());
        when(hierarchyRepository.findAllBelow(10)).thenReturn(Set.of(11, 12));

        DomainException e = assertThrows(DomainException.class, () -> service.setJuniors(10, List.of(11, 12)));
        assertEquals(HttpStatus.CONFLICT, e.getStatus());
    }

    @Test
    void refusesAJuniorWithPermissionsTheActorLacks() {
        role(10, "helper");
        role(11, "admin");
        when(hierarchyRepository.findJuniors(10)).thenReturn(List.of());
        when(permissionRepository.findEffectiveKeysOfRole(11)).thenReturn(Set.of("MANAGE_USERS"));
        when(permissionRepository.findEffectivePermissionKeys(1, null)).thenReturn(Set.of("MANAGE_ROLES"));

        assertThrows(ForbiddenException.class, () -> service.setJuniors(10, List.of(11)));
        verify(hierarchyRepository, never()).add(anyInt(), anyInt());
    }

    @Test
    void removingAJuniorRunsTheLockOutRule() {
        role(10, "admin");
        when(hierarchyRepository.findJuniors(10)).thenReturn(List.of(new RoleRef(11, "organiser")), List.of());
        when(permissionRepository.countUsersHoldingAll(AccessAdministrationRules.LOCK_OUT_KEYS)).thenReturn(0L);

        DomainException e = assertThrows(DomainException.class, () -> service.setJuniors(10, List.of()));
        assertEquals(HttpStatus.CONFLICT, e.getStatus());
        verify(hierarchyRepository).remove(10, 11);
    }
}
