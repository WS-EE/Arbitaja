package com.arbitaja.backend.pam.core.port.in.permission;

import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import lombok.NonNull;

import java.util.Set;

/**
 * CheckAccess of the NIST RBAC model: the one function every permission check calls
 * (spec 0005). Modules reach it through their {@code out/security} gateway adapters.
 */
public interface CheckAccessUseCase {

    /**
     * @param username      the principal
     * @param permissions   every key the request needs ("all of", never "any of")
     * @param competitionId the competition the object belongs to, or {@code null} for global objects
     * @return whether the principal holds every key in that scope; {@code false} for an unknown user
     */
    boolean checkAccess(@NonNull String username, @NonNull PermissionCode[] permissions, Integer competitionId);

    /**
     * The principal's effective permission keys in a scope ({@code null} = global).
     */
    Set<PermissionCode> effectivePermissions(@NonNull String username, Integer competitionId);
}
