package com.arbitaja.backend.pam.core.port.out.user;

import com.arbitaja.backend.pam.core.domain.model.User;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

/**
 * Output port for user persistence operations.
 * This is the interface that the domain uses to interact with persistence.
 */
public interface UserRepositoryPort {

    /**
     * Find user by ID
     *
     * @param id User ID
     * @return Optional containing user if found
     */
    Optional<User> findById(@NonNull Integer id);

    /**
     * Find user by username
     *
     * @param username Username
     * @return Optional containing user if found
     */
    Optional<User> findByUsername(@NonNull String username);

    /** The user's id, without loading the user. */
    Optional<Integer> findIdByUsername(@NonNull String username);

    /**
     * Find all users
     *
     * @return List of all users
     */
    List<User> findAll();

    /**
     * Save a user
     *
     * @param user User to save
     * @return Saved user
     */
    User save(@NonNull User user);

    /**
     * Delete a user
     *
     * @param user User to delete
     */
    void delete(@NonNull User user);

    /**
     * @return names of the competitions the user organizes
     */
    List<String> findOrganizedCompetitionNames(@NonNull Integer userId);

    /**
     * @return true if any scoring history entry was added by the user
     */
    boolean hasRecordedScores(@NonNull Integer userId);

    /**
     * Check if user exists by username
     *
     * @param username Username to check
     * @return true if user exists
     */
    boolean existsByUsername(@NonNull String username);

    Page<User> findPaged(String search, Pageable pageable);

    /** Users whose personal data has this email, ignoring case. */
    List<User> findByEmailIgnoreCase(@NonNull String email);

    /** The user whose personal data row this is, if any. */
    Optional<User> findByPersonalDataId(@NonNull Integer personalDataId);
}

