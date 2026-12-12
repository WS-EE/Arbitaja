package com.arbitaja.backend.pam.core.port.in.session;

import com.arbitaja.backend.pam.core.domain.model.AccessSession;
import lombok.NonNull;

/**
 * SessionRoles and SessionPermissions of the logged-in user.
 */
public interface GetSessionUseCase {

    AccessSession currentSession(@NonNull String username);

    /**
     * Switches on exactly these roles from dynamic separation-of-duties sets (the others stay
     * off); roles outside dynamic sets are always active. 400 for a role the user doesn't hold or
     * that isn't in a dynamic set, 409 if a dynamic set would be broken.
     */
    AccessSession setActiveRoles(@NonNull String username, @NonNull java.util.List<Integer> roleIds);
}
