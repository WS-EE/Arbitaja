package com.arbitaja.backend.scoring.core.port.out.check;

import com.arbitaja.backend.scoring.core.domain.model.check.CheckRun;
import lombok.NonNull;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The latest run per check and competitor (spec 0023), so the table never grows past checks × competitors.
 */
public interface CheckRunRepositoryPort {

    Optional<CheckRun> find(@NonNull Integer checkId, @NonNull Integer competitorId);

    boolean existsRunId(@NonNull UUID runId);

    /** Stores the run as the latest for its check and competitor, replacing the one before. */
    void saveLatest(@NonNull CheckRun run);

    List<CheckRun> findInCompetition(@NonNull Integer competitionId);

    /** When the stored run of each check and competitor started: without the output, for a batch of outcomes. */
    List<RunStart> findRunStarts(@NonNull Integer competitionId);

    /** Which of these run ids are stored already. */
    Set<UUID> findExistingRunIds(@NonNull Collection<UUID> runIds);

    record RunStart(Integer checkId, Integer competitorId, Instant startedAt) {
    }
}
