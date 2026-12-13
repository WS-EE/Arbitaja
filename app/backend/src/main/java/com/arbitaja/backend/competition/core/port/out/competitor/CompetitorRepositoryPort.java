package com.arbitaja.backend.competition.core.port.out.competitor;

import com.arbitaja.backend.competition.core.domain.model.Competitor;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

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

    Page<Competitor> findPaged(String search, Pageable pageable);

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
