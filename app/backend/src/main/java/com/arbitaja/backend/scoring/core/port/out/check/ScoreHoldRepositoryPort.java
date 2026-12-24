package com.arbitaja.backend.scoring.core.port.out.check;

import com.arbitaja.backend.scoring.core.domain.model.ScoreHold;
import lombok.NonNull;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Holds of checked criteria (spec 0023): at most one open hold per competitor and criterion.
 */
public interface ScoreHoldRepositoryPort {

    Optional<ScoreHold> findOpen(@NonNull Integer competitionId, @NonNull Integer competitorId, @NonNull Integer criterionId);

    List<ScoreHold> findOpenInCompetition(@NonNull Integer competitionId);

    /** Returns true only when this call opened a new hold. */
    boolean holdIfNotHeld(@NonNull Integer competitionId, @NonNull Integer competitorId, @NonNull Integer criterionId,
                            Integer userId, @NonNull Instant at);

    void release(@NonNull Integer holdId, Integer userId, @NonNull Instant at);
}
