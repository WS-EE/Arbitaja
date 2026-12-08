package com.arbitaja.backend.scoring.adapter.in.web.annotations;

import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import jakarta.validation.constraints.NotNull;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresScoringPermission {
    @NotNull ScoringPermissionCode[] value();

    /**
     * The path variable holding the competition the check is scoped to (spec 0005 phase 4). Empty:
     * a global check. A role limited to that competition then counts with its scopable permissions.
     */
    String competitionParam() default "";
}
