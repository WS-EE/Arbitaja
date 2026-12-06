package com.arbitaja.backend.pam.core.application.auth;

import com.arbitaja.backend.pam.core.domain.model.Permission;
import com.arbitaja.backend.pam.core.domain.model.UserCredentials;
import com.arbitaja.backend.pam.core.port.in.auth.LoadUserCredentialsUseCase;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Loads a user's password hash and permission keys for authentication.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LoadUserCredentialsService implements LoadUserCredentialsUseCase {

    private final UserRepositoryPort userRepository;
    private final PermissionRepositoryPort permissionRepository;

    @Override
    public Optional<UserCredentials> loadByUsername(@NonNull String username) {
        return userRepository.findByUsername(username)
            .map(user -> new UserCredentials(
                user.getUsername(),
                user.getSaltedPassword(),
                permissionRepository.findByUserId(user.getId()).stream()
                    .map(Permission::getKey)
                    .collect(Collectors.toSet())
            ));
    }
}
