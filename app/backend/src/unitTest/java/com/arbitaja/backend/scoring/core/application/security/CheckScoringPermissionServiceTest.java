package com.arbitaja.backend.scoring.core.application.security;

import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import com.arbitaja.backend.scoring.core.port.out.security.ScoringPermissionGatewayPort;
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
class CheckScoringPermissionServiceTest {

    @Mock
    private ScoringPermissionGatewayPort permissionGateway;

    @InjectMocks
    private CheckScoringPermissionService service;

    @Test
    void assertUserHasPermissionsReturnsTrueWhenGatewayConfirmsPermissions() {
        ScoringPermissionCode[] permissions = {ScoringPermissionCode.VIEW_SCORING_RESULTS};
        when(permissionGateway.userHasPermissions("alice", permissions, null)).thenReturn(true);

        boolean result = service.assertUserHasPermissions("alice", permissions, null);

        assertTrue(result);
        verify(permissionGateway).userHasPermissions("alice", permissions, null);
    }

    @Test
    void assertUserHasPermissionsReturnsFalseWhenGatewayRejectsPermissions() {
        ScoringPermissionCode[] permissions = {ScoringPermissionCode.MANAGE_SCORING_CRITERIA};
        when(permissionGateway.userHasPermissions("bob", permissions, null)).thenReturn(false);

        boolean result = service.assertUserHasPermissions("bob", permissions, null);

        assertFalse(result);
        verify(permissionGateway).userHasPermissions("bob", permissions, null);
    }
}
