package com.arbitaja.backend.pam.core.port.out.session;

/**
 * The login sessions of other users (spec 0016): ends them when an administrator resets a
 * password, renames the user or turns off their password login, so an old session can't
 * keep working with the old credentials.
 */
public interface UserSessionsPort {

    /** Ends every login session of the user; their next request gets 401. */
    void endSessionsOf(String username);
}
