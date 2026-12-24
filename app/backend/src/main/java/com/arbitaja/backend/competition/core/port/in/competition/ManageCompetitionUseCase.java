package com.arbitaja.backend.competition.core.port.in.competition;

import com.arbitaja.backend.competition.core.domain.model.Competition;
import lombok.*;

import java.sql.Timestamp;
import java.util.List;

/**
 * Input port for mutating competition state.
 */
public interface ManageCompetitionUseCase {

    Competition createCompetition(@NonNull UpsertCompetitionCommand command);

    Competition updateCompetition(@NonNull Integer id, @NonNull UpsertCompetitionCommand command);

    Competition addCompetitorToCompetition(@NonNull Integer competitionId, @NonNull Integer competitorId);

    Competition removeCompetitorFromCompetition(@NonNull Integer competitionId, @NonNull Integer competitorId);

    Competition overwriteCompetitionCompetitors(@NonNull Integer competitionId, List<Integer> competitorIds);

    /**
     * Deletes a competition. Without scores it is removed at once, as before; with scores it must be archived,
     * the actor needs the global DELETE_SCORING_RESULTS, and it is only marked deleted until the purge (spec 0024).
     */
    void deleteCompetition(@NonNull Integer id, String competitionName, @NonNull String actorUsername);

    /** Makes an ended competition with published scores read-only (spec 0024). */
    Competition archiveCompetition(@NonNull Integer id, @NonNull String actorUsername);

    Competition unarchiveCompetition(@NonNull Integer id);

    /** Brings a deleted competition back, still archived. */
    Competition restoreCompetition(@NonNull Integer id);

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertCompetitionCommand {
        @NonNull
        private String name;
        /** May be null here: {@code Competition.validateTimes()} refuses a missing time with 400 (spec 0019). */
        private Timestamp startTime;
        private Timestamp endTime;
        private Timestamp scoreShowtime;
        private Boolean publishScores;
        private Integer organizerId;
    }
}

