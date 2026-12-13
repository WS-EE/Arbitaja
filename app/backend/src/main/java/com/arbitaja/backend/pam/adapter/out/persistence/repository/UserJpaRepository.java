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

    @Query("SELECT u FROM UserJpaEntity u JOIN u.personalData pd WHERE LOWER(pd.email) = LOWER(:email) ORDER BY u.id")
    List<UserJpaEntity> findByEmailIgnoreCase(@Param("email") String email);

    @Query("SELECT u FROM UserJpaEntity u WHERE u.personalData.id = :personalDataId")
    List<UserJpaEntity> findByPersonalDataId(@Param("personalDataId") Integer personalDataId);

    // competition and scoring_history are not mapped in PAM, so these are native queries.
    @Query(value = "SELECT name FROM competition WHERE organizer_id = :userId ORDER BY name", nativeQuery = true)
    List<String> findOrganizedCompetitionNames(@Param("userId") Integer userId);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM scoring_history WHERE added_by_user_id = :userId UNION ALL SELECT 1 FROM scoring_history_deleted WHERE added_by_user_id = :userId)", nativeQuery = true)
    boolean existsScoringHistoryAddedBy(@Param("userId") Integer userId);
}

