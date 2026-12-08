package com.arbitaja.backend.pam.core.application.permission;

import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CheckAccessServiceTest {

    @Mock
    private UserRepositoryPort userRepositoryPort;

    @Mock
    private PermissionRepositoryPort permissionRepositoryPort;

    @Mock
    private CompetitionScopePort competitionScope;

    private CheckAccessService checkAccessService;

    @BeforeEach
    void setUp() {
        checkAccessService = new CheckAccessService(userRepositoryPort, new SessionPermissions(
            new EffectivePermissions(permissionRepositoryPort, competitionScope), permissionRepositoryPort,
            new com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties(org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.sod.SodConstraintRepositoryPort.class), org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort.class), org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort.class), org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.session.SessionRolesPort.class))));
    }

    @Test
    void allowsWhenEveryRequestedKeyIsEffective() {
        when(userRepositoryPort.findIdByUsername("alice")).thenReturn(Optional.of(7));
        when(permissionRepositoryPort.findEffectivePermissionKeys(7, null))
            .thenReturn(Set.of("VIEW_USERS", "VIEW_PERMISSIONS", "MANAGE_USERS"));

        assertTrue(checkAccessService.checkAccess("alice",
            new PermissionCode[]{PermissionCode.VIEW_USERS, PermissionCode.VIEW_PERMISSIONS}, null));
    }

    @Test
    void deniesWhenOneRequestedKeyIsMissing() {
        when(userRepositoryPort.findIdByUsername("bob")).thenReturn(Optional.of(8));
        when(permissionRepositoryPort.findEffectivePermissionKeys(8, null)).thenReturn(Set.of("VIEW_USERS"));

        assertFalse(checkAccessService.checkAccess("bob",
            new PermissionCode[]{PermissionCode.VIEW_USERS, PermissionCode.VIEW_PERMISSIONS}, null));
    }

    @Test
    void passesTheCompetitionScopeToTheQuery() {
        when(userRepositoryPort.findIdByUsername("judge")).thenReturn(Optional.of(9));
        when(permissionRepositoryPort.findEffectivePermissionKeys(9, 12)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));

        assertTrue(checkAccessService.checkAccess("judge",
            new PermissionCode[]{PermissionCode.RECORD_SCORING_RESULTS}, 12));
    }

    @Test
    void deniesAnUnknownUserWithoutQueryingPermissions() {
        when(userRepositoryPort.findIdByUsername("missing")).thenReturn(Optional.empty());

        assertFalse(checkAccessService.checkAccess("missing", new PermissionCode[]{PermissionCode.VIEW_USERS}, null));
        verify(permissionRepositoryPort, never()).findEffectivePermissionKeys(anyInt(), any());
    }

    @Test
    void effectivePermissionsIgnoresKeysTheCodeDoesNotKnow() {
        when(userRepositoryPort.findIdByUsername("alice")).thenReturn(Optional.of(7));
        when(permissionRepositoryPort.findEffectivePermissionKeys(7, null)).thenReturn(Set.of("VIEW_USERS", "LEGACY_KEY"));

        assertEquals(Set.of(PermissionCode.VIEW_USERS), checkAccessService.effectivePermissions("alice", null));
    }

    @Test
    void aCompetitorCantRecordOrSeeUnpublishedResultsInTheirOwnCompetitionEvenThroughAGlobalRole() {
        when(userRepositoryPort.findIdByUsername("carol")).thenReturn(Optional.of(10));
        when(permissionRepositoryPort.findEffectivePermissionKeys(10, 12))
            .thenReturn(Set.of("RECORD_SCORING_RESULTS", "VIEW_UNPUBLISHED_RESULTS", "VIEW_SCORING_RESULTS"));
        when(competitionScope.isCompetitorIn(10, 12)).thenReturn(true);

        assertEquals(Set.of(PermissionCode.VIEW_SCORING_RESULTS), checkAccessService.effectivePermissions("carol", 12));
        assertFalse(checkAccessService.checkAccess("carol", new PermissionCode[]{PermissionCode.RECORD_SCORING_RESULTS}, 12));
    }

    @Test
    void theConflictOfInterestRuleDoesNotApplyGlobally() {
        when(userRepositoryPort.findIdByUsername("carol")).thenReturn(Optional.of(10));
        when(permissionRepositoryPort.findEffectivePermissionKeys(10, null)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));

        assertTrue(checkAccessService.checkAccess("carol", new PermissionCode[]{PermissionCode.RECORD_SCORING_RESULTS}, null));
        verify(competitionScope, never()).isCompetitorIn(anyInt(), anyInt());
    }
}
