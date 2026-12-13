package com.arbitaja.backend.competition.core.port.in.competition;

import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.DeletedCompetition;
import com.arbitaja.backend.competition.core.domain.model.ScoresOutsideTimes;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;

/**
 * Input port for querying competitions.
 */
public interface GetCompetitionUseCase {

    List<Competition> getAllCompetitions();

    Competition getCompetitionById(@NonNull Integer id);

    Competition getCompetitionByName(@NonNull String name);

    Page<Competition> getCompetitionsPaged(String search, Pageable pageable);

    Page<Competition> getCompetitionsPaged(String search, String status, Pageable pageable);

    /**
     * Returns every competition the competitor takes part in.
     *
     * @throws com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException
     *     if the competitor does not exist
     */
    List<Competition> getCompetitionsByCompetitorId(@NonNull Integer competitorId);

    /** Deleted competitions with their purge dates, newest deletion first (spec 0024). */
    Page<DeletedCompetition> getDeletedCompetitions(Pageable pageable);

    /**
     * The competition's current scores that would fall outside the given times (spec 0027), so an admin can
     * confirm before moving them. 404 for a missing or deleted competition, 400 for times that
     * {@code Competition.validateTimes()} refuses.
     */
    ScoresOutsideTimes getScoresOutsideTimes(@NonNull Integer id, Instant start, Instant end);
}
