package com.arbitaja.backend.pam.adapter.out.persistence.repository;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.ApiKeyJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ApiKeyJpaRepository
    extends JpaRepository<ApiKeyJpaEntity, Integer>, JpaSpecificationExecutor<ApiKeyJpaEntity> {

    Optional<ApiKeyJpaEntity> findByKeyHash(String keyHash);

    List<ApiKeyJpaEntity> findByUserIdOrderByCreatedAtDescIdDesc(Integer userId);

    @Query(value = "SELECT id FROM \"user\" WHERE id = :userId FOR NO KEY UPDATE", nativeQuery = true)
    Integer lockOwner(@Param("userId") Integer userId);

    @Query("SELECT COUNT(k) FROM ApiKeyJpaEntity k WHERE k.userId = :userId AND k.revokedAt IS NULL AND k.expiresAt > :now")
    long countActive(@Param("userId") Integer userId, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE ApiKeyJpaEntity k SET k.revokedAt = :at WHERE k.id = :id AND k.revokedAt IS NULL")
    void revoke(@Param("id") Integer id, @Param("at") Instant at);

    /** At most once a minute per key, so a busy script doesn't write on every request. */
    @Modifying
    @Query("""
        UPDATE ApiKeyJpaEntity k SET k.lastUsedAt = :at
        WHERE k.id = :id AND (k.lastUsedAt IS NULL OR k.lastUsedAt < :before)
        """)
    void markUsed(@Param("id") Integer id, @Param("at") Instant at, @Param("before") Instant before);

    /** Renewing an agent key (spec 0023): its older keys stop once the new one is used. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
        UPDATE ApiKeyJpaEntity k SET k.revokedAt = :at
        WHERE k.userId = :userId AND k.kind = 'agent' AND k.id < :keptKeyId AND k.revokedAt IS NULL
        """)
    void revokeOtherAgentKeys(@Param("userId") Integer userId, @Param("keptKeyId") Integer keptKeyId,
                              @Param("at") Instant at);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM ApiKeyJpaEntity k WHERE k.userId = :userId")
    void deleteByOwner(@Param("userId") Integer userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE ApiKeyJpaEntity k SET k.createdByUserId = NULL WHERE k.createdByUserId = :userId")
    void clearCreator(@Param("userId") Integer userId);

    @Query(value = "SELECT name FROM competition WHERE id = :id AND deleted_at IS NULL", nativeQuery = true)
    Optional<String> findCompetitionName(@Param("id") Integer id);
}
