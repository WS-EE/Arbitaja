package com.arbitaja.backend.competition.core.domain.model;

import com.arbitaja.backend.competition.core.domain.exception.ValidationException;
import lombok.*;

import java.sql.Timestamp;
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
}

