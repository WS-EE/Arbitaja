package com.arbitaja.backend.pam.core.port.out.role;

import com.arbitaja.backend.pam.core.domain.model.Role;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

/**
 * Output port for role persistence operations.
 */
public interface RoleRepositoryPort {

    /**
     * Find role by ID
     *
     * @param id Role ID
     * @return Optional containing role if found
     */
    Optional<Role> findById(@NonNull Integer id);

    /**
     * Find role by name
     *
     * @param name Role name
     * @return Optional containing role if found
     */
    Optional<Role> findByName(@NonNull String name);

    /**
     * The system role every new user gets ({@link Role#DEFAULT_ROLE_NAME} with {@code is_system}).
     */
    Optional<Role> findDefaultRole();

    /**
     * Find all roles
     *
     * @return List of all roles
     */
    List<Role> findAll();

    /**
     * Find roles by user ID
     *
     * @param userId User ID
     * @return List of roles for the user
     */
    List<Role> findByUserId(@NonNull Integer userId);

    /**
     * Save a role
     *
     * @param role Role to save
     * @return Saved role
     */
    Role save(@NonNull Role role);

    /**
     * Delete a role
     *
     * @param role Role to delete
     */
    void delete(@NonNull Role role);

    /**
     * @return how many users have the role
     */
    long countUsersWithRole(@NonNull Integer roleId);

    Page<Role> findPaged(String search, Pageable pageable);
}

