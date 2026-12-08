package com.arbitaja.backend.pam.adapter.in.web.aop;

import com.arbitaja.backend.pam.adapter.in.web.annotations.RequiresPermission;
import com.arbitaja.backend.pam.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.port.in.permission.CheckAccessUseCase;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Enforces {@link RequiresPermission} through CheckAccess: 401 without a login, 403 without
 * every listed key.
 */
@Aspect
@Component
@RequiredArgsConstructor
public class PermissionAspect {

    private final CheckAccessUseCase checkAccessUseCase;

    @Around("@annotation(requiresPermission)")
    public Object checkPermission(
        ProceedingJoinPoint joinPoint,
        RequiresPermission requiresPermission
    ) throws Throwable {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            throw new AuthenticationRequiredException();
        }
        if (!checkAccessUseCase.checkAccess(auth.getName(), requiresPermission.value(), null)) {
            throw new ForbiddenException("Missing required permissions");
        }
        return joinPoint.proceed();
    }
}
