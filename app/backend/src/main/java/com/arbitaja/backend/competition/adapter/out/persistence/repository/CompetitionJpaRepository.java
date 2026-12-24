package com.arbitaja.backend.competition.adapter.out.persistence.repository;

import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitionJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Deleted competitions (spec 0024) are skipped by every query here except the ones named "Deleted",
 * so the rest of the module never sees them.
 */
public interface CompetitionJpaRepository extends JpaRepository<CompetitionJpaEntity, Integer> {

    Optional<CompetitionJpaEntity> findByIdAndDeletedAtIsNull(Integer id);

    @Query(value = "SELECT id FROM competition WHERE id = :id FOR NO KEY UPDATE", nativeQuery = true)
    Optional<Integer> lockIncludingDeleted(@Param("id") Integer id);

    @Query(value = "SELECT name FROM competition WHERE id = :id AND deleted_at < :cutoff FOR UPDATE",
        nativeQuery = true)
    Optional<String> lockDeletedForPurge(@Param("id") Integer id, @Param("cutoff") Instant cutoff);

    List<CompetitionJpaEntity> findAllByDeletedAtIsNull();

    CompetitionJpaEntity findByNameAndDeletedAtIsNull(String name);

    /** Any competition with the name, deleted ones included: a deleted competition's name stays taken. */
    List<CompetitionJpaEntity> findByName(String name);

    Optional<CompetitionJpaEntity> findByIdAndDeletedAtIsNotNull(Integer id);

    @Query("SELECT cc.competition FROM CompetitorCompetitionJpaEntity cc " +
           "WHERE cc.competitor.id = :competitorId AND cc.competition.deletedAt IS NULL " +
           "ORDER BY cc.competition.startTime DESC")
    List<CompetitionJpaEntity> findByCompetitorId(@Param("competitorId") Integer competitorId);

    @Query(value = """
        SELECT (SELECT COUNT(*) FROM scoring_history WHERE competition_id = :competitionId)
             + (SELECT COUNT(*) FROM scoring_history_deleted WHERE competition_id = :competitionId)""",
        nativeQuery = true)
    long countScores(@Param("competitionId") Integer competitionId);

    /**
     * One row: current scores before the start and the earliest of them, current scores after the end and the
     * latest of them (spec 0027). A replaced score is left out, its correction counts (it keeps the score time).
     */
    @Query(value = """
        SELECT COUNT(*) FILTER (WHERE sh.created_at < :start),
               MIN(sh.created_at) FILTER (WHERE sh.created_at < :start),
               COUNT(*) FILTER (WHERE sh.created_at > :end),
               MAX(sh.created_at) FILTER (WHERE sh.created_at > :end)
        FROM scoring_history sh
        WHERE sh.competition_id = :competitionId
          AND NOT EXISTS (SELECT 1 FROM scoring_history r WHERE r.replaces_id = sh.id)""", nativeQuery = true)
    List<Object[]> findCurrentScoresOutside(@Param("competitionId") Integer competitionId,
                                            @Param("start") Timestamp start, @Param("end") Timestamp end);

    @Query(value = """
        SELECT c.id, c.name, c.deleted_at, u.username,
               (SELECT COUNT(*) FROM scoring_history sh WHERE sh.competition_id = c.id)
        FROM competition c LEFT JOIN "user" u ON u.id = c.deleted_by_user_id
        WHERE c.deleted_at IS NOT NULL
        ORDER BY c.deleted_at DESC, c.id DESC
        """, countQuery = "SELECT COUNT(*) FROM competition WHERE deleted_at IS NOT NULL", nativeQuery = true)
    Page<Object[]> findDeleted(Pageable pageable);

    @Query(value = "SELECT id FROM competition WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff ORDER BY id",
        nativeQuery = true)
    List<Integer> findDeletedBefore(@Param("cutoff") Instant cutoff);

    /** The archived or deleted competitions the competitor is in, deleted ones first. */
    @Query(value = """
        WITH linked AS MATERIALIZED (
            SELECT c.id, c.name, c.archived_at, c.deleted_at
            FROM competition c JOIN competitor_competition cc ON cc.competition_id = c.id
            WHERE cc.competitor_id = :competitorId ORDER BY c.id FOR SHARE OF c
        )
        SELECT id, name, archived_at, deleted_at FROM linked WHERE archived_at IS NOT NULL OR deleted_at IS NOT NULL
        ORDER BY deleted_at IS NULL, id
        """, nativeQuery = true)
    List<Object[]> findArchivedOrDeletedOfCompetitor(@Param("competitorId") Integer competitorId);

    @Query(value = "SELECT competitor_id FROM competitor_competition WHERE competition_id = :competitionId",
        nativeQuery = true)
    List<Integer> findMemberIds(@Param("competitionId") Integer competitionId);

    @Modifying
    @Query(value = "DELETE FROM competitor_competition WHERE competition_id = :competitionId", nativeQuery = true)
    void deleteMemberships(@Param("competitionId") Integer competitionId);

    // Last step of a removal: clear the persistence context so the same transaction no longer finds the row.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM competition WHERE id = :competitionId", nativeQuery = true)
    void deleteRow(@Param("competitionId") Integer competitionId);

    // PAM owns user_role and api_key; this module only counts and clears what points at a competition. The
    // Server Built-in Agent's account doesn't count: the backend made it, and it goes with the competition
    // (spec 0042, specs/0041.*).
    @Query(value = """
        SELECT COUNT(*) FROM user_role ur
        WHERE ur.competition_id = :competitionId
          AND NOT EXISTS (SELECT 1 FROM scoring_agent a
                          WHERE a.user_id = ur.user_id AND a.competition_id = :competitionId AND a.builtin)
        """, nativeQuery = true)
    long countRoleAssignments(@Param("competitionId") Integer competitionId);

    @Query(value = """
        SELECT COUNT(*) FROM api_key k
        WHERE k.competition_id = :competitionId AND k.revoked_at IS NULL AND k.expires_at > now()
          AND NOT EXISTS (SELECT 1 FROM scoring_agent a
                          WHERE a.user_id = k.user_id AND a.competition_id = :competitionId AND a.builtin)
        """, nativeQuery = true)
    long countActiveApiKeys(@Param("competitionId") Integer competitionId);

    /** Revoked and expired keys limited to the competition: dead credentials, not history. */
    @Modifying
    @Query(value = "DELETE FROM api_key WHERE competition_id = :competitionId", nativeQuery = true)
    void deleteApiKeys(@Param("competitionId") Integer competitionId);

    // The scoring module owns competition_scoring_criteria; this module does not map it.
    @Modifying
    @Query(value = "DELETE FROM competition_scoring_criteria WHERE competition_id = :competitionId", nativeQuery = true)
    void deleteCriterionLinks(@Param("competitionId") Integer competitionId);

    @Query("SELECT c FROM CompetitionJpaEntity c " +
           "WHERE c.deletedAt IS NULL " +
           "AND (:search IS NULL OR :search = '' OR LOWER(c.name) LIKE LOWER(CONCAT('%', :search, '%'))) " +
           "AND (:status IS NULL OR :status = '' OR :status = 'ALL' " +
           "OR (:status = 'UPCOMING' AND c.startTime > :now) " +
           "OR (:status = 'ONGOING' AND c.startTime <= :now AND c.endTime >= :now) " +
           "OR (:status = 'FINISHED' AND c.endTime < :now))")
    Page<CompetitionJpaEntity> findBySearchAndStatus(
        @Param("search") String search,
        @Param("status") String status,
        @Param("now") Timestamp now,
        Pageable pageable
    );
}

