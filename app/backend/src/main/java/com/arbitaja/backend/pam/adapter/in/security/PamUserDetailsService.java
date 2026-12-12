package com.arbitaja.backend.pam.adapter.in.security;

import com.arbitaja.backend.pam.core.domain.model.UserCredentials;
import com.arbitaja.backend.pam.core.port.in.auth.LoadUserCredentialsUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Inbound adapter that lets Spring Security (form login and remember-me) load users from PAM.
 *
 * <p>Granted authorities are the user's permission keys (e.g. {@code ACCESS_ADMIN_PANEL}, {@code VIEW_USERS}).
 * Endpoint authorization does not rely on them; the module permission aspects check
 * permissions through PAM directly.</p>
 */
@Service
@RequiredArgsConstructor
@Log4j2
public class PamUserDetailsService implements UserDetailsService {

    private final LoadUserCredentialsUseCase loadUserCredentialsUseCase;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        if (username == null || username.isBlank()) {
            throw new UsernameNotFoundException("User not found");
        }
        UserCredentials credentials = loadUserCredentialsUseCase.loadByUsername(username)
            .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        log.debug("Loaded user for authentication: {}", credentials.username());
        return User.withUsername(credentials.username())
            .password(credentials.passwordHash())
            // Script accounts: no password login (Spring refuses a disabled user), keys still work.
            .disabled(!credentials.loginEnabled())
            .authorities(credentials.permissionKeys().stream()
                .map(SimpleGrantedAuthority::new)
                .toList())
            .build();
    }
}
