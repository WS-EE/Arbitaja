package com.arbitaja.backend.scoring.core.port.in.history;

import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import lombok.Setter;

/**
 * Input port for adding scoring history entries: with a personal API key, or with the Add score form
 * (spec 0024). Both follow the same rules.
 */
public interface RecordScoringHistoryUseCase {

    ScoringHistoryEntry recordScore(@NonNull RecordScoringCommand command);

    /**
     * The Add score form (spec 0024): the logged-in user's score at the server's time, by exactly the rules of
     * {@link #recordScore}. The permission is checked by the endpoint, in the competition.
     */
    ScoringHistoryEntry recordScoreInApp(@NonNull AddScoreInAppCommand command);

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RecordScoringCommand {
        @NonNull
        private Integer competitionId;
        @NonNull
        private Integer competitorId;
        @NonNull
        private Integer scoringCriterionId;
        @NonNull
        private Double points;
        /** The key's user: recorded as {@code added_by_user_id} and checked with CheckAccess. */
        @NonNull
        private Integer recordedByUserId;
        @NonNull
        private String recordedByUsername;
        /** The competition the key is limited to, or null. */
        private Integer competitionLimit;
    }

    @Builder
    record AddScoreInAppCommand(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                @NonNull Integer criterionId, @NonNull Double points, String reason,
                                @NonNull String username) {
    }
}
