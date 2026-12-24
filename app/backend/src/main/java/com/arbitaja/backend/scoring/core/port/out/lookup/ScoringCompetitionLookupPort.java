package com.arbitaja.backend.scoring.core.port.out.lookup;

import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import lombok.NonNull;

import java.util.Optional;

/**
 * Output port for loading the competition projection scoring needs.
 */
public interface ScoringCompetitionLookupPort {

    Optional<ScoringCompetition> findById(@NonNull Integer competitionId);

    /** Read current state after score locks. Keep competition and agent routing changes out until commit. */
    Optional<ScoringCompetition> findForScoring(@NonNull Integer competitionId);

    /** Exclude other routing changes and new agent assignments or reports until commit. */
    Optional<ScoringCompetition> findForRoutingChange(@NonNull Integer competitionId);

    boolean existsById(@NonNull Integer competitionId);
}
