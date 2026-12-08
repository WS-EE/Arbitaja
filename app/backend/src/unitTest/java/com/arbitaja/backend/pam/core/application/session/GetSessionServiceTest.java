package com.arbitaja.backend.pam.core.application.session;

import com.arbitaja.backend.pam.core.application.permission.EffectivePermissions;
import com.arbitaja.backend.pam.core.domain.model.AccessSession;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetSessionServiceTest {

    @Mock
    private UserRepositoryPort userRepository;
    @Mock
    private UserRoleRepositoryPort userRoleRepository;
    @Mock
    private PermissionRepositoryPort permissionRepository;
    @Mock
    private CompetitionScopePort competitionScope;

    private GetSessionService service;

    @BeforeEach
    void setUp() {
        var effective = new EffectivePermissions(permissionRepository, competitionScope);
        var sod = new com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties(org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.sod.SodConstraintRepositoryPort.class), org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort.class), org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort.class), org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.session.SessionRolesPort.class));
        service = new GetSessionService(userRepository, userRoleRepository, competitionScope,
            new com.arbitaja.backend.pam.core.application.permission.SessionPermissions(effective, permissionRepository, sod),
            sod, org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.session.SessionRolesPort.class));
    }

    @Test
    void listsPermissionsGloballyAndInEveryCompetitionWhereTheyDiffer() {
        when(userRepository.findIdByUsername("dana")).thenReturn(Optional.of(4));
        when(userRoleRepository.findByUserId(4)).thenReturn(List.of(
            new RoleAssignment(1, 4, "dana", 2, "user", null, null, null, null, null),
            new RoleAssignment(2, 4, "dana", 7, "judge", 1, "admin", null, 12, "Final")));
        when(competitionScope.competitionsWhereCompetitor(4)).thenReturn(Set.of(13));
        when(permissionRepository.findEffectivePermissionKeys(4, null)).thenReturn(Set.of("VIEW_SCORING_RESULTS"));
        when(permissionRepository.findEffectivePermissionKeys(4, 12))
            .thenReturn(Set.of("VIEW_SCORING_RESULTS", "RECORD_SCORING_RESULTS"));
        when(permissionRepository.findEffectivePermissionKeys(4, 13)).thenReturn(Set.of("VIEW_SCORING_RESULTS"));
        when(competitionScope.isCompetitorIn(4, 12)).thenReturn(false);
        when(competitionScope.isCompetitorIn(4, 13)).thenReturn(true);

        AccessSession session = service.currentSession("dana");

        assertEquals(Set.of("VIEW_SCORING_RESULTS"), session.permissions());
        assertEquals(Set.of("VIEW_SCORING_RESULTS", "RECORD_SCORING_RESULTS"), session.competitionPermissions().get(12));
        assertEquals(Set.of("VIEW_SCORING_RESULTS"), session.competitionPermissions().get(13));
        assertEquals(2, session.assignments().size());
    }
}
