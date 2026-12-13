package com.arbitaja.backend.competition.core.port.out.competition;

import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.CompetitionUse;
import com.arbitaja.backend.competition.core.domain.model.DeletedCompetition;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Output port for persistence operations on competitions. Every method skips deleted competitions
 * (spec 0024) unless its name says "deleted".
 */
public interface CompetitionRepositoryPort {

    List<Competition> findAll();

    Optional<Competition> findById(@NonNull Integer id);

    Optional<Competition> findByName(@NonNull String name);

    boolean existsByName(@NonNull String name);

    boolean existsByNameAndIdNot(@NonNull String name, @NonNull Integer id);

    Competition save(@NonNull Competition competition);

    /**
     * @return true if any scoring history entry references the competition
     */
    boolean hasScoringHistory(@NonNull Integer id);

    /** Role assignments (user_role) limited to the competition. */
    long countRoleAssignments(@NonNull Integer id);

    /** API keys limited to the competition that still work (not revoked, not expired). */
    long countActiveApiKeys(@NonNull Integer id);

    /**
     * Deletes the competition with its competitor memberships, criterion links and the revoked or
     * expired API keys limited to it.
     */
    void deleteById(@NonNull Integer id);

    Page<Competition> findPaged(String search, Pageable pageable);

    Page<Competition> findPaged(String search, String status, Pageable pageable);

    List<Competition> findByCompetitorId(@NonNull Integer competitorId);

    /** When the deleted competition with this name was deleted, if one holds it: its name stays taken. */
    Optional<Instant> findDeletionOfName(@NonNull String name);

    Optional<Competition> findDeletedById(@NonNull Integer id);

    Page<DeletedCompetition> findDeleted(Pageable pageable);

    /** Recorded scores, deleted ones included: they stay restorable until the purge (spec 0024). */
    long countScores(@NonNull Integer id);

    void markArchived(@NonNull Integer id, Integer userId, @NonNull Instant at);

    void clearArchived(@NonNull Integer id);

    void markDeleted(@NonNull Integer id, Integer userId, @NonNull Instant at);

    void clearDeleted(@NonNull Integer id);

    /** Archived and deleted competitions the competitor is in, deleted ones first. */
    List<CompetitionUse> findArchivedOrDeletedOfCompetitor(@NonNull Integer competitorId);

    /** Deleted competitions whose deletion is older than the cutoff: due for the purge. */
    List<Integer> findDeletedBefore(@NonNull Instant cutoff);

    /** Removes a deleted competition's row and memberships for good; returns the competitors that were in it. */
    List<Integer> purge(@NonNull Integer id);
}
