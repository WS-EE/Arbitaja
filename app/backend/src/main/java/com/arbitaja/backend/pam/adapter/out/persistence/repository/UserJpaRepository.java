package com.arbitaja.backend.pam.adapter.out.persistence.repository;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.UserJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserJpaRepository extends JpaRepository<UserJpaEntity, Integer> {
    Optional<UserJpaEntity> findByUsername(String username);

    boolean existsByUsername(String username);

    @Query("SELECT u.id FROM UserJpaEntity u WHERE u.username = :username")
    Optional<Integer> findIdByUsername(@Param("username") String username);

    @Query("SELECT u FROM UserJpaEntity u LEFT JOIN u.personalData pd " +
           "WHERE (:search IS NULL OR :search = '' " +
           "OR LOWER(u.username) LIKE LOWER(CONCAT('%', :search, '%')) " +
           "OR LOWER(pd.fullName) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<UserJpaEntity> findBySearchTerm(@Param("search") String search, Pageable pageable);

    @Query("SELECT u FROM UserJpaEntity u JOIN u.personalData pd WHERE LOWER(TRIM(pd.email)) = LOWER(:email) ORDER BY u.id")
    List<UserJpaEntity> findByEmailIgnoreCase(@Param("email") String email);

    @Query("SELECT u FROM UserJpaEntity u JOIN u.personalData pd WHERE LOWER(TRIM(pd.fullName)) = LOWER(:fullName) "
        + "ORDER BY u.id")
    List<UserJpaEntity> findByFullNameIgnoreCase(@Param("fullName") String fullName);

    /** The competitors linked to the user (spec 0034): id and alias. */
    @Query(value = "SELECT id, alias FROM competitor WHERE user_id = :userId ORDER BY id", nativeQuery = true)
    List<Object[]> findLinkedCompetitors(@Param("userId") Integer userId);

    /**
     * Before the user is deleted (spec 0034): each linked competitor's own data becomes a copy of the user's, so
     * competitions without kept data show what they showed. Kept data stays.
     */
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = """
        UPDATE personal_data own
        SET full_name = upd.full_name, email = upd.email, school_id = upd.school_id
        FROM competitor c
        JOIN "user" u ON u.id = c.user_id
        JOIN personal_data upd ON upd.id = u.personal_data_id
        WHERE c.user_id = :userId AND own.id = c.personal_data_id""", nativeQuery = true)
    void copyUserDataToLinkedCompetitors(@Param("userId") Integer userId);

    @org.springframework.data.jpa.repository.Modifying
    @Query(value = "UPDATE competitor SET user_id = NULL WHERE user_id = :userId", nativeQuery = true)
    void unlinkCompetitors(@Param("userId") Integer userId);

    // competition and scoring_history are not mapped in PAM, so these are native queries.
    @Query(value = "SELECT name FROM competition WHERE organizer_id = :userId AND deleted_at IS NULL ORDER BY name",
        nativeQuery = true)
    List<String> findOrganizedCompetitionNames(@Param("userId") Integer userId);

    /** Agent name and competition name of the scoring agent whose account this user is (one row at most). */
    @Query(value = "SELECT a.name, c.name FROM scoring_agent a JOIN competition c ON c.id = a.competition_id "
        + "WHERE a.user_id = :userId ORDER BY a.id LIMIT 1", nativeQuery = true)
    List<Object[]> findAgentOfAccount(@Param("userId") Integer userId);

    /** Name and {@code deleted_at} of each deleted competition the user organized, oldest deletion first. */
    @Query(value = "SELECT name, deleted_at FROM competition WHERE organizer_id = :userId AND deleted_at IS NOT NULL "
        + "ORDER BY deleted_at, name", nativeQuery = true)
    List<Object[]> findOrganizedDeletedCompetitions(@Param("userId") Integer userId);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM scoring_history WHERE added_by_user_id = :userId UNION ALL SELECT 1 FROM scoring_history_deleted WHERE added_by_user_id = :userId)", nativeQuery = true)
    boolean existsScoringHistoryAddedBy(@Param("userId") Integer userId);
}

