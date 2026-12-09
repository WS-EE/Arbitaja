package com.arbitaja.backend.pam.adapter.out.session;

import com.arbitaja.backend.pam.core.port.out.session.UserSessionsPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

/**
 * Ends sessions through Spring Security's {@link SessionRegistry} (registered in
 * {@code common/security/SecurityConfig}). Expired sessions are refused by the
 * {@code ConcurrentSessionFilter} on their next request.
 */
@Component
@RequiredArgsConstructor
@Log4j2
public class SessionRegistryUserSessionsAdapter implements UserSessionsPort {

    private final SessionRegistry sessionRegistry;

    @Override
    public void endSessionsOf(String username) {
        int ended = 0;
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            if (username.equals(nameOf(principal))) {
                for (SessionInformation session : sessionRegistry.getAllSessions(principal, false)) {
                    session.expireNow();
                    ended++;
                }
            }
        }
        log.info("Ended {} sessions of user {}", ended, username);
    }

    private static String nameOf(Object principal) {
        return principal instanceof UserDetails details ? details.getUsername() : String.valueOf(principal);
    }
}
