package com.arbitaja.backend.competition.adapter.in.web.annotations;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import jakarta.validation.constraints.NotNull;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresCompetitionPermission {
    @NotNull CompetitionPermissionCode[] value();

    /**
     * The path variable holding the competition the check is scoped to (spec 0005 phase 4). Empty:
     * a global check. A role limited to that competition then counts with its scopable permissions.
     */
    String competitionParam() default "";
}

