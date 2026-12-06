package com.arbitaja.backend.competition.core.port.out.competition;

import com.arbitaja.backend.competition.core.domain.model.Competition;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

/**
 * Output port for persistence operations on competitions.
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

    /**
     * Deletes the competition with its competitor memberships and criterion links.
     */
    void deleteById(@NonNull Integer id);

    Page<Competition> findPaged(String search, Pageable pageable);

    Page<Competition> findPaged(String search, String status, Pageable pageable);

    List<Competition> findByCompetitorId(@NonNull Integer competitorId);
}

