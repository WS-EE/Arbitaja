package com.arbitaja.backend.competition.core.domain.model;

import com.arbitaja.backend.competition.core.domain.exception.StateConflictException;
import com.arbitaja.backend.competition.core.domain.exception.ValidationException;
import lombok.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Core domain model for competition management.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class Competition {

    private Integer id;
    private String name;
    private Timestamp startTime;
    private Timestamp endTime;
    private Timestamp scoreShowtime;
    private Boolean publishScores;
    private CompetitionOrganizer organizer;
    /** Set while the competition is archived (spec 0024): it is read-only then. */
    private Instant archivedAt;
    private String archivedByUsername;

    @Builder.Default
    private Set<CompetitionCompetitor> competitors = new LinkedHashSet<>();

    /**
     * Refuses times that break scoring or the public chart (spec 0019): both start and end set, the end
     * after the start, and a show time, if set, within start … end (equal to either end is allowed;
     * at the end time it means "no hidden period").
     */
    public void validateTimes() {
        if (startTime == null || endTime == null) {
            throw ValidationException.timesRequired();
        }
        if (!endTime.after(startTime)) {
            throw ValidationException.endNotAfterStart();
        }
        if (scoreShowtime != null && (scoreShowtime.before(startTime) || scoreShowtime.after(endTime))) {
            throw ValidationException.showtimeOutsideCompetition();
        }
    }

    public boolean isArchived() {
        return archivedAt != null;
    }

    /** An archived competition is read-only: its times, name, publishing, competitors and criteria links. */
    public void assertNotArchived() {
        if (isArchived()) {
            throw StateConflictException.archived(name);
        }
    }

    /** Archiving needs the competition to have ended and its scores to be published (spec 0024). */
    public void assertCanArchive(@NonNull Instant now) {
        if (isArchived()) {
            throw StateConflictException.alreadyArchived(name);
        }
        if (endTime == null || endTime.toInstant().isAfter(now)) {
            throw StateConflictException.notEnded();
        }
        if (!Boolean.TRUE.equals(publishScores)) {
            throw StateConflictException.notPublished();
        }
    }
}
