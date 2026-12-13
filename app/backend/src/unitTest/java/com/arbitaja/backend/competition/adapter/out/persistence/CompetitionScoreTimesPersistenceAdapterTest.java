package com.arbitaja.backend.competition.adapter.out.persistence;

import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitionJpaRepository;
import com.arbitaja.backend.competition.core.domain.model.ScoresOutsideTimes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/** Spec 0027: the query's one row becomes the counts, with the earliest and latest score times. */
@ExtendWith(MockitoExtension.class)
class CompetitionScoreTimesPersistenceAdapterTest {

    private static final Instant START = Instant.parse("2026-04-06T09:00:00Z");
    private static final Instant END = Instant.parse("2026-04-06T18:00:00Z");

    @Mock
    private CompetitionJpaRepository competitionRepository;

    @InjectMocks
    private CompetitionScoreTimesPersistenceAdapter adapter;

    @Test
    void mapsTheCountsAndTimes() {
        Timestamp first = Timestamp.from(Instant.parse("2026-04-06T07:27:00Z"));
        Timestamp last = Timestamp.from(Instant.parse("2026-04-06T19:42:00Z"));
        when(competitionRepository.findCurrentScoresOutside(5, Timestamp.from(START), Timestamp.from(END)))
            .thenReturn(List.<Object[]>of(new Object[]{12L, first, 91L, last}));

        ScoresOutsideTimes outside = adapter.findScoresOutside(5, START, END);

        assertEquals(new ScoresOutsideTimes(12, first.toInstant(), 91, last.toInstant()), outside);
        assertTrue(outside.any());
    }

    @Test
    void noScoresOutsideHasNoTimes() {
        when(competitionRepository.findCurrentScoresOutside(5, Timestamp.from(START), Timestamp.from(END)))
            .thenReturn(List.<Object[]>of(new Object[]{0L, null, 0L, null}));

        ScoresOutsideTimes outside = adapter.findScoresOutside(5, START, END);

        assertEquals(ScoresOutsideTimes.NONE, outside);
        assertFalse(outside.any());
    }
}
