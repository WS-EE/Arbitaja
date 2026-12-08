package com.arbitaja.backend.competition.adapter.in.web.aop;

import com.arbitaja.backend.competition.adapter.in.web.annotations.RequiresCompetitionPermission;
import com.arbitaja.backend.competition.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.competition.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.competition.core.port.in.security.CheckCompetitionPermissionUseCase;
import com.arbitaja.backend.common.web.RequestPathVariables;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Competition-specific permission guard delegating checks to PAM.
 */
@Aspect
@Component
@RequiredArgsConstructor
public class CompetitionPermissionAspect {

	private final CheckCompetitionPermissionUseCase checkPermissionUseCase;

	@Around("@annotation(requiresCompetitionPermission)")
	public Object checkPermission(
		ProceedingJoinPoint joinPoint,
		RequiresCompetitionPermission requiresCompetitionPermission
	) throws Throwable {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null) {
			throw new AuthenticationRequiredException();
		}
		boolean hasPermissions = checkPermissionUseCase.assertUserHasPermissions(
			auth.getName(), requiresCompetitionPermission.value(),
			RequestPathVariables.integer(requiresCompetitionPermission.competitionParam()));
		if (!hasPermissions) {
			throw new ForbiddenException("Missing required competition permissions");
		}

		return joinPoint.proceed();
	}
}


