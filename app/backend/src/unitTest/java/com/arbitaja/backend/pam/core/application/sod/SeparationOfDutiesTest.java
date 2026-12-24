package com.arbitaja.backend.pam.core.application.sod;

import com.arbitaja.backend.pam.core.domain.enums.SodKind;
import com.arbitaja.backend.pam.core.domain.exception.SodException;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import com.arbitaja.backend.pam.core.domain.model.SodConstraint;
import com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.session.SessionRolesPort;
import com.arbitaja.backend.pam.core.port.out.sod.SodConstraintRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SeparationOfDutiesTest {

    private static final RoleRef CASHIER = new RoleRef(1, "cashier");
    private static final RoleRef AUDITOR = new RoleRef(2, "auditor");
    private static final RoleRef SENIOR = new RoleRef(3, "senior");

    @Mock
    private SodConstraintRepositoryPort constraints;
    @Mock
    private UserRoleRepositoryPort userRoleRepository;
    @Mock
    private RoleHierarchyRepositoryPort hierarchyRepository;
    @Mock
    private SessionRolesPort sessionRoles;

    private SeparationOfDuties sod;

    @BeforeEach
    void setUp() {
        sod = new SeparationOfDuties(constraints, userRoleRepository, hierarchyRepository, sessionRoles);
        when(hierarchyRepository.findAllBelow(anyInt())).thenReturn(Set.of());
    }

    private static RoleAssignment assignment(RoleRef role, Integer competitionId) {
        return new RoleAssignment(role.id() * 10, 7, "dana", role.id(), role.name(), null, null, null, competitionId, null);
    }

    private static SodConstraint set(SodKind kind) {
        return new SodConstraint(1, "money", kind, 2, List.of(CASHIER, AUDITOR), null, null);
    }

    @Test
    void staticSetIsBrokenThroughInheritance() {
        when(constraints.findAll()).thenReturn(List.of(set(SodKind.STATIC)));
        when(userRoleRepository.findByUserId(7)).thenReturn(List.of(assignment(CASHIER, null), assignment(SENIOR, null)));
        when(hierarchyRepository.findAllBelow(3)).thenReturn(Set.of(2));

        SodException e = assertThrows(SodException.class, () -> sod.assertAssignmentsAllowed(7));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT, e.getStatus());
    }

    @Test
    void rolesInDifferentCompetitionsDontAddUp() {
        when(constraints.findAll()).thenReturn(List.of(set(SodKind.STATIC)));
        when(userRoleRepository.findByUserId(7)).thenReturn(List.of(assignment(CASHIER, 12), assignment(AUDITOR, 13)));

        assertDoesNotThrow(() -> sod.assertAssignmentsAllowed(7));
    }

    @Test
    void aGlobalRoleCountsInEveryCompetition() {
        when(constraints.findAll()).thenReturn(List.of(set(SodKind.STATIC)));
        when(userRoleRepository.findByUserId(7)).thenReturn(List.of(assignment(CASHIER, null), assignment(AUDITOR, 13)));

        assertThrows(SodException.class, () -> sod.assertAssignmentsAllowed(7));
    }

    @Test
    void withoutDynamicSetsEveryRoleIsActive() {
        when(constraints.findByKind(SodKind.DYNAMIC)).thenReturn(List.of());

        assertNull(sod.activeAssignedRoleIds(7));
    }

    @Test
    void dynamicSetRolesAreOffUntilSwitchedOn() {
        when(constraints.findByKind(SodKind.DYNAMIC)).thenReturn(List.of(set(SodKind.DYNAMIC)));
        when(userRoleRepository.findByUserId(7)).thenReturn(
            List.of(assignment(CASHIER, null), assignment(AUDITOR, null), assignment(SENIOR, null)));
        when(sessionRoles.chosenDynamicRoleIds()).thenReturn(Set.of(2));

        assertEquals(Set.of(2, 3), sod.activeAssignedRoleIds(7).assigned());
    }

    @Test
    void aNewInheritanceClearsOnlyConflictingSelections() {
        RoleRef unrelated = new RoleRef(4, "unrelated");
        when(constraints.findByKind(SodKind.DYNAMIC)).thenReturn(List.of(set(SodKind.DYNAMIC),
            new SodConstraint(2, "other", SodKind.DYNAMIC, 2, List.of(unrelated, new RoleRef(5, "extra")), null, null)));
        when(userRoleRepository.findByUserId(7)).thenReturn(
            List.of(assignment(CASHIER, 12), assignment(SENIOR, null), assignment(unrelated, null)));
        when(sessionRoles.chosenDynamicRoleIds()).thenReturn(Set.of(CASHIER.id(), unrelated.id()));
        when(hierarchyRepository.findAllBelow(SENIOR.id())).thenReturn(Set.of(AUDITOR.id()));

        var active = sod.activeAssignedRoleIds(7);
        assertEquals(Set.of(SENIOR.id(), unrelated.id()), active.assigned());
        assertEquals(Set.of(), active.blockedJuniors(12));
        verify(sessionRoles).setChosenDynamicRoleIds(Set.of(unrelated.id()));
    }

    @Test
    void automaticRolesCountTogetherOnlyInTheSameScope() {
        RoleRef second = new RoleRef(4, "second");
        when(constraints.findAll()).thenReturn(List.of(set(SodKind.DYNAMIC)));
        when(hierarchyRepository.findAllBelow(SENIOR.id())).thenReturn(Set.of(CASHIER.id()));
        when(hierarchyRepository.findAllBelow(second.id())).thenReturn(Set.of(AUDITOR.id()));
        when(userRoleRepository.findByUserId(7)).thenReturn(
            List.of(assignment(SENIOR, 12), assignment(second, 13)),
            List.of(assignment(SENIOR, null), assignment(second, 13)));

        assertDoesNotThrow(() -> sod.assertAssignmentsAllowed(7));
        assertThrows(SodException.class, () -> sod.assertAssignmentsAllowed(7));
    }

    @Test
    void anOldConflictBlocksOnlyTheInheritedRolesInTheAffectedScope() {
        RoleRef second = new RoleRef(4, "second");
        when(constraints.findByKind(SodKind.DYNAMIC)).thenReturn(List.of(set(SodKind.DYNAMIC)));
        when(hierarchyRepository.findAllBelow(SENIOR.id())).thenReturn(Set.of(CASHIER.id()));
        when(hierarchyRepository.findAllBelow(second.id())).thenReturn(Set.of(AUDITOR.id()));
        when(userRoleRepository.findByUserId(7)).thenReturn(
            List.of(assignment(SENIOR, null), assignment(second, 13)));

        var active = sod.activeAssignedRoleIds(7);
        assertEquals(Set.of(SENIOR.id(), second.id()), active.assigned());
        assertEquals(Set.of(CASHIER.id(), AUDITOR.id()), active.blockedJuniors(13));
        assertEquals(Set.of(), active.blockedJuniors(null));
        assertEquals(Set.of(), active.blockedJuniors(12));
    }

    @Test
    void removingTheLastSwitchForASeniorCannotBreakAnotherSet() {
        var old = new SodConstraint(2, "switch", SodKind.DYNAMIC, 2,
            List.of(SENIOR, new RoleRef(4, "other")), null, null);
        var stillSwitchable = new SodConstraint(3, "other switch", SodKind.DYNAMIC, 2,
            List.of(SENIOR, new RoleRef(5, "extra")), null, null);
        when(constraints.findByKind(SodKind.DYNAMIC)).thenReturn(
            List.of(set(SodKind.DYNAMIC), old, stillSwitchable), List.of(set(SodKind.DYNAMIC), old));
        when(hierarchyRepository.findAllBelow(SENIOR.id())).thenReturn(Set.of(CASHIER.id(), AUDITOR.id()));
        when(userRoleRepository.findByRoleId(SENIOR.id())).thenReturn(List.of(assignment(SENIOR, null)));
        when(userRoleRepository.findByUserId(7)).thenReturn(List.of(assignment(SENIOR, null)));

        assertDoesNotThrow(() -> sod.assertDynamicChange(old, null));
        assertThrows(SodException.class, () -> sod.assertDynamicChange(old, null));
    }

    @Test
    void anApiKeyUsesEveryRole() {
        when(constraints.findByKind(SodKind.DYNAMIC)).thenReturn(List.of(set(SodKind.DYNAMIC)));
        when(sessionRoles.isApiKeyRequest()).thenReturn(true);

        assertNull(sod.activeAssignedRoleIds(7));
    }

    @Test
    void switchingOnTooManyDynamicRolesIsRefused() {
        when(constraints.findByKind(SodKind.DYNAMIC)).thenReturn(List.of(set(SodKind.DYNAMIC)));
        when(userRoleRepository.findByUserId(7)).thenReturn(List.of(assignment(CASHIER, null), assignment(AUDITOR, null)));

        assertThrows(SodException.class, () -> sod.assertDynamicSetsHold(7, Set.of(1, 2)));
        assertDoesNotThrow(() -> sod.assertDynamicSetsHold(7, Set.of(1)));
    }
}
