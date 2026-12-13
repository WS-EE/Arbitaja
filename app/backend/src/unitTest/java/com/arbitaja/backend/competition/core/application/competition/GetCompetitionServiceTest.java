package com.arbitaja.backend.competition.core.application.competition;

import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.exception.ValidationException;
import com.arbitaja.backend.competition.core.domain.model.CompetitionCompetitor;
import com.arbitaja.backend.competition.core.domain.model.ScoresOutsideTimes;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionCompetitorQueryPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionMembershipPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionScoreTimesPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetCompetitionServiceTest {

    @Mock
    private CompetitionRepositoryPort competitionRepository;

    @Mock
    private CompetitionCompetitorQueryPort competitionCompetitorQuery;

    @Mock
    private CompetitionMembershipPort competitionMembershipPort;

    @Mock
    private CompetitionScoreTimesPort scoreTimes;

    @InjectMocks
    private GetCompetitionService service;

    private static final Instant START = Instant.parse("2026-04-06T09:00:00Z");
    private static final Instant END = Instant.parse("2026-04-06T18:00:00Z");

    /** Spec 0027: the counts come from the port for the asked times, not the stored ones. */
    @Test
    void scoresOutsideTimesAreCountedForTheAskedTimes() {
        ScoresOutsideTimes outside = new ScoresOutsideTimes(12, Instant.parse("2026-04-06T07:27:00Z"),
            91, Instant.parse("2026-04-06T19:42:00Z"));
        when(competitionRepository.findById(5)).thenReturn(Optional.of(Competition.builder().id(5).build()));
        when(scoreTimes.findScoresOutside(5, START, END)).thenReturn(outside);

        assertEquals(outside, service.getScoresOutsideTimes(5, START, END));
    }

    @Test
    void scoresOutsideTimesRefuseBadTimesWithTheFormMessages() {
        when(competitionRepository.findById(5)).thenReturn(Optional.of(Competition.builder().id(5).build()));

        assertEquals("The end time must be after the start time",
            assertThrows(ValidationException.class, () -> service.getScoresOutsideTimes(5, END, START)).getMessage());
        assertEquals("Start and end time are required",
            assertThrows(ValidationException.class, () -> service.getScoresOutsideTimes(5, null, END)).getMessage());
        verify(scoreTimes, never()).findScoresOutside(any(), any(), any());
    }

    @Test
    void scoresOutsideTimesOfAMissingCompetitionIs404() {
        when(competitionRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.getScoresOutsideTimes(404, START, END));
        verify(scoreTimes, never()).findScoresOutside(any(), any(), any());
    }

    @Test
    void getCompetitionByIdReturnsCompetitionWithCompetitors() {
        Competition competition = Competition.builder()
            .id(5)
            .name("Final")
            .startTime(Timestamp.valueOf("2026-04-06 09:00:00"))
            .endTime(Timestamp.valueOf("2026-04-06 18:00:00"))
            .build();

        Set<CompetitionCompetitor> competitors = Set.of(
            CompetitionCompetitor.builder().id(1).fullName("Alice").alias("A").build()
        );

        when(competitionRepository.findById(5)).thenReturn(Optional.of(competition));
        when(competitionCompetitorQuery.findByCompetitionId(5)).thenReturn(competitors);

        Competition result = service.getCompetitionById(5);

        assertEquals("Final", result.getName());
        assertEquals(1, result.getCompetitors().size());
    }

    @Test
    void getAllCompetitionsEnrichesEachCompetition() {
        Competition c1 = Competition.builder().id(1).name("One").build();
        Competition c2 = Competition.builder().id(2).name("Two").build();

        when(competitionRepository.findAll()).thenReturn(List.of(c1, c2));
        when(competitionCompetitorQuery.findByCompetitionId(1)).thenReturn(Set.of());
        when(competitionCompetitorQuery.findByCompetitionId(2)).thenReturn(Set.of());

        List<Competition> result = service.getAllCompetitions();

        assertEquals(2, result.size());
    }

    @Test
    void getCompetitionByNameThrowsWhenMissing() {
        when(competitionRepository.findByName("missing")).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.getCompetitionByName("missing"));
    }

    @Test
    void getCompetitionsByCompetitorIdReturnsEnrichedCompetitions() {
        Competition c1 = Competition.builder().id(11).name("Regional").build();
        Competition c2 = Competition.builder().id(12).name("National").build();
        Set<CompetitionCompetitor> competitors = Set.of(
            CompetitionCompetitor.builder().id(3).fullName("Carol").alias("C").build()
        );

        when(competitionMembershipPort.existsCompetitor(3)).thenReturn(true);
        when(competitionRepository.findByCompetitorId(3)).thenReturn(List.of(c1, c2));
        when(competitionCompetitorQuery.findByCompetitionId(11)).thenReturn(competitors);
        when(competitionCompetitorQuery.findByCompetitionId(12)).thenReturn(competitors);

        List<Competition> result = service.getCompetitionsByCompetitorId(3);

        assertEquals(2, result.size());
        assertEquals("Regional", result.get(0).getName());
        assertEquals(1, result.get(1).getCompetitors().size());
    }

    @Test
    void getCompetitionsByCompetitorIdThrowsWhenCompetitorMissing() {
        when(competitionMembershipPort.existsCompetitor(99)).thenReturn(false);

        assertThrows(EntityNotFoundException.class, () -> service.getCompetitionsByCompetitorId(99));
        verify(competitionRepository, never()).findByCompetitorId(99);
    }
}
