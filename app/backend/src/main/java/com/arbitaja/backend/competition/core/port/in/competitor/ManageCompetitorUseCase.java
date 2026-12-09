package com.arbitaja.backend.competition.core.port.in.competitor;

import com.arbitaja.backend.competition.core.domain.model.Competitor;
import lombok.*;

/**
 * Input port for creating and editing competitors.
 */
public interface ManageCompetitorUseCase {

    Competitor createCompetitor(@NonNull UpsertCompetitorCommand command);

    Competitor updateCompetitor(@NonNull Integer id, @NonNull UpsertCompetitorCommand command);

    /**
     * Deletes a competitor together with its competition memberships and scoring group
     * structures.
     *
     * @throws com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException
     *     if the competitor does not exist
     * @throws com.arbitaja.backend.competition.core.domain.exception.EntityInUseException
     *     if scores have already been recorded for the competitor
     */
    void deleteCompetitor(@NonNull Integer id);

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertCompetitorCommand {
        @NonNull
        private String alias;
        @NonNull
        private Integer publicDisplayNameType;
        private Integer personalDataId;
        private String fullName;
        private String email;
        private Integer schoolId;
        private Integer competitionId;
        /** Use the personal data of the user with {@code email} (spec 0020). */
        private boolean linkToUser;
    }
}

