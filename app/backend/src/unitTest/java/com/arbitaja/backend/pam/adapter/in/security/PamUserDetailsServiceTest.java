package com.arbitaja.backend.pam.adapter.in.security;

import com.arbitaja.backend.pam.core.domain.model.UserCredentials;
import com.arbitaja.backend.pam.core.port.in.auth.LoadUserCredentialsUseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PamUserDetailsServiceTest {

    @Mock
    private LoadUserCredentialsUseCase loadUserCredentialsUseCase;

    @InjectMocks
    private PamUserDetailsService service;

    @Test
    void loadUserByUsernameMapsCredentialsToUserDetails() {
        when(loadUserCredentialsUseCase.loadByUsername("admin"))
            .thenReturn(Optional.of(new UserCredentials("admin", "$2a$10$hash", true, Set.of("ACCESS_ADMIN_PANEL", "VIEW_USERS"))));

        UserDetails details = service.loadUserByUsername("admin");

        assertEquals("admin", details.getUsername());
        assertEquals("$2a$10$hash", details.getPassword());
        assertEquals(Set.of("ACCESS_ADMIN_PANEL", "VIEW_USERS"), details.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .collect(Collectors.toSet()));
        org.junit.jupiter.api.Assertions.assertTrue(details.isEnabled());
    }

    @Test
    void scriptAccountsWithoutPasswordLoginAreDisabled() {
        when(loadUserCredentialsUseCase.loadByUsername("ansible"))
            .thenReturn(Optional.of(new UserCredentials("ansible", "$2a$10$hash", false, Set.of())));

        org.junit.jupiter.api.Assertions.assertFalse(service.loadUserByUsername("ansible").isEnabled());
    }

    @Test
    void loadUserByUsernameThrowsForUnknownUser() {
        when(loadUserCredentialsUseCase.loadByUsername("ghost")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("ghost"));
    }

    @Test
    void loadUserByUsernameThrowsForBlankUsername() {
        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername(" "));
        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername(null));
        verify(loadUserCredentialsUseCase, never()).loadByUsername(anyString());
    }
}
