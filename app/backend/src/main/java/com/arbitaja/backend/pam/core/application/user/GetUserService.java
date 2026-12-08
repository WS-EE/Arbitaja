package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.user.GetUserUseCase;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Application service implementing user query use cases.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GetUserService implements GetUserUseCase {

    private final UserRepositoryPort userRepository;
    private final PermissionRepositoryPort permissionRepository;

    @Override
    public Optional<User> getUserByUsername(@NonNull String username) {
        return userRepository.findByUsername(username);
    }

    @Override
    public List<User> getAllUsers() {
        return userRepository.findAll();
    }

    @Override
    public User getUserProfile(@NonNull Integer userId) {
        return userRepository.findById(userId)
            .orElseThrow(() -> EntityNotFoundException.user(userId));
    }

    @Override
    public Page<User> getUsersPaged(String search, Pageable pageable) {
        return userRepository.findPaged(search, pageable);
    }

    @Override
    public java.util.Map<Integer, java.util.Set<String>> globalPermissionKeys(@NonNull java.util.Collection<Integer> userIds) {
        java.util.Map<Integer, java.util.Set<String>> found = permissionRepository.findGlobalPermissionKeysOfUsers(userIds);
        java.util.Map<Integer, java.util.Set<String>> keys = new java.util.HashMap<>();
        userIds.forEach(id -> keys.put(id, found.getOrDefault(id, java.util.Set.of())));
        return keys;
    }
}

