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

    /** Lock through commit and read the current state before any change, including membership changes. */
    Optional<Competition> findForUpdate(@NonNull Integer id);

    Optional<Competition> findByName(@NonNull String name);

    boolean existsByName(@NonNull String name);

    boolean existsByNameAndIdNot(@NonNull String name, @NonNull Integer id);

    Competition save(@NonNull Competition competition);

    /** Role assignments (user_role) limited to the competition, but the built-in agent's (spec 0042). */
    long countRoleAssignments(@NonNull Integer id);

    /** API keys limited to the competition that still work (not revoked, not expired), but the built-in agent's. */
    long countActiveApiKeys(@NonNull Integer id);

    Page<Competition> findPaged(String search, Pageable pageable);

    Page<Competition> findPaged(String search, String status, Pageable pageable);

    List<Competition> findByCompetitorId(@NonNull Integer competitorId);

    /** When the deleted competition with this name was deleted, if one holds it: its name stays taken. */
    Optional<Instant> findDeletionOfName(@NonNull String name);

    /** Lock through commit before restoring a deleted competition. */
    Optional<Competition> findDeletedForUpdate(@NonNull Integer id);

    /** Lock only if still due for the purge and return the name for its audit event. */
    Optional<String> lockDeletedForPurge(@NonNull Integer id, @NonNull Instant cutoff);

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

    /**
     * Removes the competition's row and memberships for good, after scoring and PAM removed theirs (the purge, and
     * deleting a competition without scores); returns the competitors that were in it.
     */
    List<Integer> purge(@NonNull Integer id);
}
