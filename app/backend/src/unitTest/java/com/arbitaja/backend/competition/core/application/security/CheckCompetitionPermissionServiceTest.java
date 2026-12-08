package com.arbitaja.backend.competition.core.application.security;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import com.arbitaja.backend.competition.core.port.out.security.CompetitionPermissionGatewayPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CheckCompetitionPermissionServiceTest {

    @Mock
    private CompetitionPermissionGatewayPort permissionGateway;

    @InjectMocks
    private CheckCompetitionPermissionService service;

    @Test
    void assertUserHasPermissionsReturnsTrueWhenGatewayConfirmsPermissions() {
        CompetitionPermissionCode[] permissions = {CompetitionPermissionCode.VIEW_COMPETITIONS};
        when(permissionGateway.userHasPermissions("alice", permissions, null)).thenReturn(true);

        boolean result = service.assertUserHasPermissions("alice", permissions, null);

        assertTrue(result);
        verify(permissionGateway).userHasPermissions("alice", permissions, null);
    }

    @Test
    void assertUserHasPermissionsReturnsFalseWhenGatewayRejectsPermissions() {
        CompetitionPermissionCode[] permissions = {CompetitionPermissionCode.MANAGE_COMPETITIONS};
        when(permissionGateway.userHasPermissions("bob", permissions, null)).thenReturn(false);

        boolean result = service.assertUserHasPermissions("bob", permissions, null);

        assertFalse(result);
        verify(permissionGateway).userHasPermissions("bob", permissions, null);
    }
}

