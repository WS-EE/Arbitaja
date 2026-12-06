package com.arbitaja.backend.pam.core.application.auth;

import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.domain.model.UserCredentials;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoadUserCredentialsServiceTest {

    @Mock
    private UserRepositoryPort userRepository;

    @Mock
    private PermissionRepositoryPort permissionRepository;

    @InjectMocks
    private LoadUserCredentialsService service;

    @Test
    void loadByUsernameReturnsHashAndPermissionKeys() {
        User user = User.builder().id(4).username("judge").saltedPassword("$2a$10$hash").build();
        when(userRepository.findByUsername("judge")).thenReturn(Optional.of(user));
        when(permissionRepository.findByUserId(4)).thenReturn(List.of(
            Permission.builder().id(1).name("Admin").key("ADMIN").build(),
            Permission.builder().id(2).name("View users").key("VIEW_USERS").build()
        ));

        Optional<UserCredentials> result = service.loadByUsername("judge");

        assertTrue(result.isPresent());
        assertEquals("judge", result.get().username());
        assertEquals("$2a$10$hash", result.get().passwordHash());
        assertEquals(Set.of("ADMIN", "VIEW_USERS"), result.get().permissionKeys());
    }

    @Test
    void loadByUsernameReturnsEmptyForUnknownUser() {
        when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertTrue(service.loadByUsername("ghost").isEmpty());
        verify(permissionRepository, never()).findByUserId(anyInt());
    }
}
