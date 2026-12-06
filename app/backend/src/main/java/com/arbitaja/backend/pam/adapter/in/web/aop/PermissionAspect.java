package com.arbitaja.backend.pam.adapter.in.web.aop;

import com.arbitaja.backend.pam.adapter.in.web.annotations.RequiresPermission;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.port.in.permission.CheckPermissionUseCase;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Aspect
@Component
@RequiredArgsConstructor
public class PermissionAspect {

    private final CheckPermissionUseCase checkPermissionUseCase;

    @Around("@annotation(requiresPermission)")
    public Object checkPermission(
        ProceedingJoinPoint joinPoint,
        RequiresPermission requiresPermission
    ) throws Throwable {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean hasPermissions = checkPermissionUseCase.assertUserHasPermissions(auth.getName(), requiresPermission.value());
        if (!hasPermissions) {
            throw new ForbiddenException("Missing required permissions");
        }
        return joinPoint.proceed();
    }
}
