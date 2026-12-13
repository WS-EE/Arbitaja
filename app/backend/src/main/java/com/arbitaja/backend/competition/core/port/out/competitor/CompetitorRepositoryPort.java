package com.arbitaja.backend.competition.core.port.out.competitor;

import com.arbitaja.backend.competition.core.domain.model.Competitor;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Output port for competitor persistence.
 */
public interface CompetitorRepositoryPort {

	Optional<Competitor> findById(@NonNull Integer id);

	Set<Competitor> getAllCompetitors();

	boolean existsByAlias(@NonNull String alias);

	boolean existsByAliasAndIdNot(@NonNull String alias, @NonNull Integer id);

	Competitor save(@NonNull Competitor competitor);

    /** @param userId only competitors linked to this user, or null for all */
    Page<Competitor> findPaged(String search, Integer userId, Pageable pageable);

    /** The competition's competitors with their current data (spec 0034). */
    Set<Competitor> findByCompetitionId(@NonNull Integer competitionId);

    /** Links the competitor to the user, or unlinks it with null (spec 0034). */
    void setLinkedUser(@NonNull Integer competitorId, Integer userId);

    /**
     * Linking (spec 0034): every membership in a competition whose scores are published (archived and deleted ones
     * always are) that keeps nothing yet keeps the competitor's own name, email and school, read-only.
     */
    void keepOwnDataInPublishedCompetitions(@NonNull Integer competitorId);

    /** The competitions {@link #keepOwnDataInPublishedCompetitions} would keep data in, by name. */
    List<String> publishedCompetitionsWithoutKeptData(@NonNull Integer competitorId);

    /** Unlinking: removes every membership's kept data. */
    void clearKeptData(@NonNull Integer competitorId);

    /**
     * @return true if any scoring history entry references the competitor
     */
    boolean hasScoringHistory(@NonNull Integer id);

    /**
     * Deletes the competitor, its competition memberships and its scoring group structures.
     */
    void deleteById(@NonNull Integer id);

    /**
     * Purge (spec 0024): removes the given competitors that are in no competition and have no scores anywhere,
     * with their personal data unless a user or signup shares it. Returns how many competitors went.
     */
    long purgeUnused(@NonNull java.util.Collection<Integer> competitorIds);
}
