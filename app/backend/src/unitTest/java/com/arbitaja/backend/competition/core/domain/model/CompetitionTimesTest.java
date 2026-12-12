package com.arbitaja.backend.competition.core.domain.model;

import com.arbitaja.backend.competition.core.domain.exception.ValidationException;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Spec 0019: the times a competition may be saved with. */
class CompetitionTimesTest {

    private static final Timestamp START = Timestamp.valueOf("2026-04-06 09:00:00");
    private static final Timestamp END = Timestamp.valueOf("2026-04-06 18:00:00");

    private static Competition competition(Timestamp start, Timestamp end, Timestamp showtime) {
        return Competition.builder().startTime(start).endTime(end).scoreShowtime(showtime).build();
    }

    private static String refusal(Competition competition) {
        return assertThrows(ValidationException.class, competition::validateTimes).getMessage();
    }

    @Test
    void startAndEndAreRequired() {
        assertEquals("Start and end time are required", refusal(competition(null, END, null)));
        assertEquals("Start and end time are required", refusal(competition(START, null, null)));
    }

    @Test
    void theEndMustBeAfterTheStart() {
        assertEquals("The end time must be after the start time", refusal(competition(START, START, null)));
        assertEquals("The end time must be after the start time", refusal(competition(END, START, null)));
    }

    @Test
    void theShowTimeMustBeWithinTheCompetition() {
        String message = "The score show time must be between the start and the end time";
        assertEquals(message, refusal(competition(START, END, Timestamp.valueOf("2026-04-06 08:59:59"))));
        assertEquals(message, refusal(competition(START, END, Timestamp.valueOf("2026-04-06 18:00:01"))));
    }

    @Test
    void validTimesPass() {
        assertDoesNotThrow(() -> competition(START, END, null).validateTimes());
        assertDoesNotThrow(() -> competition(START, END, START).validateTimes());
        assertDoesNotThrow(() -> competition(START, END, END).validateTimes());
        assertDoesNotThrow(() -> competition(START, END, Timestamp.valueOf("2026-04-06 16:00:00")).validateTimes());
    }
}
