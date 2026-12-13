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
     * Links the competitor to a user (spec 0034): every published competition it is in keeps the competitor's own
     * data when it differs from the user's. Needs the right to change the user's rights; audited.
     */
    Competitor linkToUser(@NonNull Integer competitorId, @NonNull Integer userId);

    /** Unlinks the competitor: kept data goes, and every competition shows the competitor's own data again. */
    Competitor unlinkFromUser(@NonNull Integer competitorId);

    /** What linking would change, without changing anything. */
    LinkPreview previewLink(@NonNull Integer competitorId, @NonNull Integer userId);

    /** The person data compared when linking. */
    record PersonData(String fullName, String email, Integer schoolId, String schoolName) {
    }

    /**
     * @param differingFields {@code full_name}, {@code email}, {@code school}: where the two disagree
     * @param keptInCompetitions the published competitions that will keep showing the competitor's data
     */
    record LinkPreview(Integer competitorId, String alias, PersonData competitor, Integer userId, String username,
                       PersonData user, java.util.List<String> differingFields,
                       java.util.List<String> keptInCompetitions) {
    }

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
        private String fullName;
        private String email;
        private Integer schoolId;
        private Integer competitionId;
        /** Create only (spec 0034): link the new competitor to this user; its own data is a copy of the user's. */
        private Integer userId;
    }
}

