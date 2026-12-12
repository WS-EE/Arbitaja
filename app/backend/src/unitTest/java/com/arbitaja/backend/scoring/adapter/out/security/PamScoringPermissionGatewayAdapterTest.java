package com.arbitaja.backend.scoring.adapter.out.security;

import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.port.in.permission.CheckAccessUseCase;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PamScoringPermissionGatewayAdapterTest {

    @Mock
    private CheckAccessUseCase checkAccessUseCase;

    @InjectMocks
    private PamScoringPermissionGatewayAdapter adapter;

    @Test
    void userHasPermissionsTranslatesScoringCodesToPamCodes() {
        ScoringPermissionCode[] scoringPermissions = {
            ScoringPermissionCode.VIEW_SCORING_RESULTS,
            ScoringPermissionCode.MANAGE_SCORING_CRITERIA
        };
        ArgumentCaptor<PermissionCode[]> captor = ArgumentCaptor.forClass(PermissionCode[].class);
        when(checkAccessUseCase.checkAccess(org.mockito.ArgumentMatchers.eq("alice"), captor.capture(), org.mockito.ArgumentMatchers.eq(5)))
            .thenReturn(true);

        boolean result = adapter.userHasPermissions("alice", scoringPermissions, 5);

        assertTrue(result);
        PermissionCode[] passed = captor.getValue();
        assertEquals(2, passed.length);
        assertEquals(PermissionCode.VIEW_SCORING_RESULTS, passed[0]);
        assertEquals(PermissionCode.MANAGE_SCORING_CRITERIA, passed[1]);
    }
}
