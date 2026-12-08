package com.arbitaja.backend.pam.core.port.in.user;

import com.arbitaja.backend.pam.core.domain.model.User;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

/**
 * Input port for user query operations.
 * Defines use cases for retrieving user information.
 */
public interface GetUserUseCase {

    /**
     * Get a user by their username
     *
     * @param username The user's username
     * @return Optional containing the user if found
     */
    Optional<User> getUserByUsername(@NonNull String username);

    /**
     * Get all users in the system
     *
     * @return List of all users
     */
    List<User> getAllUsers();

    /**
     * Get user profile response with roles and permissions
     *
     * @param userId The user's ID
     * @return UserProfileResponse containing full profile data
     */
    User getUserProfile(@NonNull Integer userId);

    Page<User> getUsersPaged(String search, Pageable pageable);

    /**
     * The global permission keys of each user (every global assignment and the roles below it in
     * the hierarchy; competition assignments don't count). Users without keys map to an empty set.
     */
    java.util.Map<Integer, java.util.Set<String>> globalPermissionKeys(@NonNull java.util.Collection<Integer> userIds);
}

