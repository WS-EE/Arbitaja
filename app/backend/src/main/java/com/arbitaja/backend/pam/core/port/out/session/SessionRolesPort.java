package com.arbitaja.backend.pam.core.port.out.session;

import java.util.Set;

/**
 * The roles from dynamic separation-of-duties sets that the current login session has switched
 * on (spec 0005 phase 6). Every other assigned role is always active.
 */
public interface SessionRolesPort {

    /** The switched-on roles; empty without a session or before the user switched any on. */
    Set<Integer> chosenDynamicRoleIds();

    void setChosenDynamicRoleIds(Set<Integer> roleIds);

    /**
     * True for a request authenticated with a personal API key: a key is its own session and
     * works with every role its user is authorized for.
     */
    boolean isApiKeyRequest();
}
