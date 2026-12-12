package com.arbitaja.backend.competition.adapter.in.web.aop;

import com.arbitaja.backend.competition.adapter.in.web.annotations.RequiresCompetitionPermission;
import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import com.arbitaja.backend.competition.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.competition.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.competition.core.port.in.security.CheckCompetitionPermissionUseCase;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CompetitionPermissionAspectTest {

    @Mock
    private CheckCompetitionPermissionUseCase checkPermissionUseCase;

    @Mock
    private ProceedingJoinPoint joinPoint;

    @Mock
    private RequiresCompetitionPermission requiresCompetitionPermission;

    @InjectMocks
    private CompetitionPermissionAspect aspect;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    /** Spec 0002: a public path reaches the aspect without a login; that is 401, not an NPE (500). */
    @Test
    void checkPermissionThrowsAuthenticationRequiredWithoutLogin() throws Throwable {
        SecurityContextHolder.clearContext();

        assertThrows(AuthenticationRequiredException.class,
            () -> aspect.checkPermission(joinPoint, requiresCompetitionPermission));

        verify(joinPoint, never()).proceed();
    }

    @Test
    void checkPermissionProceedsWhenUserHasCompetitionPermissions() throws Throwable {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("alice", "pw")
        );
        CompetitionPermissionCode[] required = {CompetitionPermissionCode.VIEW_COMPETITIONS};

        when(requiresCompetitionPermission.value()).thenReturn(required);
        when(checkPermissionUseCase.assertUserHasPermissions("alice", required, null)).thenReturn(true);
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.checkPermission(joinPoint, requiresCompetitionPermission);

        assertEquals("ok", result);
        verify(joinPoint).proceed();
    }

    @Test
    void checkPermissionThrowsUnauthorizedWhenPermissionCheckReturnsFalse() throws Throwable {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("bob", "pw")
        );
        CompetitionPermissionCode[] required = {CompetitionPermissionCode.MANAGE_COMPETITIONS};

        when(requiresCompetitionPermission.value()).thenReturn(required);
        when(checkPermissionUseCase.assertUserHasPermissions("bob", required, null)).thenReturn(false);

        assertThrows(ForbiddenException.class, () -> aspect.checkPermission(joinPoint, requiresCompetitionPermission));

        verify(joinPoint, never()).proceed();
    }

    @Test
    void checkPermissionPassesAllRequestedCompetitionPermissionsToUseCase() throws Throwable {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("charlie", "pw")
        );
        CompetitionPermissionCode[] required = {
            CompetitionPermissionCode.VIEW_COMPETITIONS,
            CompetitionPermissionCode.MANAGE_COMPETITIONS
        };

        when(requiresCompetitionPermission.value()).thenReturn(required);
        when(checkPermissionUseCase.assertUserHasPermissions("charlie", required, null)).thenReturn(true);
        when(joinPoint.proceed()).thenReturn(null);

        aspect.checkPermission(joinPoint, requiresCompetitionPermission);

        verify(checkPermissionUseCase).assertUserHasPermissions("charlie", required, null);
    }
}


