package com.arbitaja.backend.scoring.core.application.dashboard;

import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.scoring.core.domain.model.CompetitionScoringCriteriaResults;
import com.arbitaja.backend.scoring.core.domain.model.CompetitorCriteriaResults;
import com.arbitaja.backend.scoring.core.domain.model.CompetitorDashboard;
import com.arbitaja.backend.scoring.core.domain.model.CriterionResult;
import com.arbitaja.backend.scoring.core.domain.model.DashboardResultRow;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetitor;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.CompetitionScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringDashboardQueryPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitorLookupPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetScoringDashboardServiceTest {

    @Mock
    private ScoringCompetitionLookupPort competitionLookup;

    @Mock
    private ScoringCompetitorLookupPort competitorLookup;

    @Mock
    private CompetitionScoringCriterionRepositoryPort competitionCriterionRepository;

    @Mock
    private ScoringDashboardQueryPort scoringDashboardQuery;

    @Mock
    private CheckSetupRepositoryPort checkSetup;

    @InjectMocks
    private GetScoringDashboardService service;

    private static final Timestamp END = Timestamp.from(Instant.parse("2026-04-06T18:00:00Z"));
    private static final Timestamp SHOWTIME = Timestamp.from(Instant.parse("2026-04-06T15:00:00Z"));

    private ScoringCompetition competition() {
        return ScoringCompetition.builder()
            .id(1)
            .name("Final")
            .startTime(Timestamp.from(Instant.parse("2026-04-06T09:00:00Z")))
            .endTime(END)
            .scoreShowtime(SHOWTIME)
            .publishScores(true)
            .build();
    }

    private ScoringCompetition unpublished() {
        ScoringCompetition competition = competition();
        competition.setPublishScores(false);
        return competition;
    }

    private ScoringCompetitor competitor(int id, String alias) {
        return ScoringCompetitor.builder()
            .id(id)
            .alias(alias)
            .publicDisplayNameType(3)
            .displayName(alias)
            .build();
    }

    @Test
    void getDashboardComputesRunningTotalForEachCompetitor() {
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition()));
        when(competitorLookup.findByCompetitionId(1)).thenReturn(List.of(competitor(10, "alice"), competitor(20, "bob")));

        Timestamp t1 = Timestamp.from(Instant.parse("2026-04-06T10:00:00Z"));
        Timestamp t2 = Timestamp.from(Instant.parse("2026-04-06T11:00:00Z"));
        Timestamp t3 = Timestamp.from(Instant.parse("2026-04-06T12:00:00Z"));

        // The repository already produces running totals via SQL window functions;
        // each row is a (competitor, timestamp, runningTotal) snapshot in order.
        DashboardResultRow aliceRow1 = DashboardResultRow.builder()
            .competitorId(10).timestamp(t1).runningTotal(3.0).build();
        DashboardResultRow aliceRow2 = DashboardResultRow.builder()
            .competitorId(10).timestamp(t2).runningTotal(5.0).build();
        DashboardResultRow aliceRow3 = DashboardResultRow.builder()
            .competitorId(10).timestamp(t3).runningTotal(7.0).build();
        DashboardResultRow bobRow = DashboardResultRow.builder()
            .competitorId(20).timestamp(t1).runningTotal(4.0).build();

        when(scoringDashboardQuery.findHistoryForCompetition(1, competition().getEndTime()))
            .thenReturn(List.of(aliceRow1, aliceRow2, aliceRow3, bobRow));

        var dashboard = service.getDashboard(1, true);

        assertEquals(2, dashboard.getCompetitors().size());
        CompetitorDashboard alice = dashboard.getCompetitors().stream()
            .filter(c -> c.getCompetitorId() == 10).findFirst().orElseThrow();
        assertEquals(7.0, alice.getTotalScore());
        assertEquals(3, alice.getResults().size());
        assertEquals(3.0, alice.getResults().get(0).getPointAmount());
        assertEquals(5.0, alice.getResults().get(1).getPointAmount());
        assertEquals(7.0, alice.getResults().get(2).getPointAmount());

        CompetitorDashboard bob = dashboard.getCompetitors().stream()
            .filter(c -> c.getCompetitorId() == 20).findFirst().orElseThrow();
        assertEquals(4.0, bob.getTotalScore());
    }

    @Test
    void getDashboardUsesScoreShowtimeWhenViewerIsNotAdminAndScoresUnpublished() {
        ScoringCompetition competition = unpublished();
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition));
        when(competitorLookup.findByCompetitionId(1)).thenReturn(List.of());
        when(scoringDashboardQuery.findHistoryForCompetition(1, SHOWTIME)).thenReturn(List.of());

        service.getDashboard(1, false);

        verify(scoringDashboardQuery).findHistoryForCompetition(1, SHOWTIME);
    }

    @Test
    void publishingLiftsTheShowtimeCutoffForEveryone() {
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition()));
        when(competitorLookup.findByCompetitionId(1)).thenReturn(List.of());
        when(scoringDashboardQuery.findHistoryForCompetition(1, END)).thenReturn(List.of());

        service.getDashboard(1, false);

        verify(scoringDashboardQuery).findHistoryForCompetition(1, END);
    }

    @Test
    void getDashboardUsesEndTimeWhenNoShowtimeIsSet() {
        ScoringCompetition competition = unpublished();
        competition.setScoreShowtime(null);
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition));
        when(competitorLookup.findByCompetitionId(1)).thenReturn(List.of());
        when(scoringDashboardQuery.findHistoryForCompetition(1, END)).thenReturn(List.of());

        service.getDashboard(1, false);

        verify(scoringDashboardQuery).findHistoryForCompetition(1, END);
    }

    @Test
    void criteriaResultsUseTheSameCutoffAsTheChart() {
        // Unpublished scores: a viewer who sees them gets the end time, in both views.
        ScoringCompetition competition = unpublished();
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition));
        when(competitorLookup.findByCompetitionId(1)).thenReturn(List.of());
        when(competitorLookup.findById(10)).thenReturn(Optional.of(competitor(10, "alice")));
        when(competitorLookup.isCompetitorInCompetition(1, 10)).thenReturn(true);
        when(competitionCriterionRepository.findCriteriaForCompetition(1)).thenReturn(List.of());

        service.getDashboard(1, true);
        service.getCriteriaResultsForCompetition(1, true);
        service.getCriteriaResultsForCompetitor(1, 10, true);

        verify(scoringDashboardQuery).findHistoryForCompetition(1, END);
        verify(scoringDashboardQuery).findLatestPerCompetitorAndCriterion(1, END);
        verify(scoringDashboardQuery).findLatestPerCriterionForCompetitor(1, 10, END);
    }

    @Test
    void withChecksAndAgentScoringOpenThereIsNoCutoffForViewersWhoSeeUnpublished() {
        // Spec 0023: agents record after the end time until closed, so the chart runs to the present.
        ScoringCompetition competition = unpublished();
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition));
        when(checkSetup.competitionHasChecks(1)).thenReturn(true);
        when(competitorLookup.findByCompetitionId(1)).thenReturn(List.of());

        service.getDashboard(1, true);

        verify(scoringDashboardQuery).findHistoryForCompetition(1, Timestamp.from(Instant.parse("9999-12-31T00:00:00Z")));
    }

    @Test
    void withChecksTheCutoffIsTheLaterOfTheEndAndTheCloseTime() {
        ScoringCompetition competition = unpublished();
        Instant closed = END.toInstant().plusSeconds(3600);
        competition.setAgentScoringClosedAt(closed);
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition));
        when(checkSetup.competitionHasChecks(1)).thenReturn(true);
        when(competitorLookup.findByCompetitionId(1)).thenReturn(List.of());
        when(competitorLookup.findById(10)).thenReturn(Optional.of(competitor(10, "alice")));
        when(competitorLookup.isCompetitorInCompetition(1, 10)).thenReturn(true);
        when(competitionCriterionRepository.findCriteriaForCompetition(1)).thenReturn(List.of());

        service.getDashboard(1, true);
        service.getCriteriaResultsForCompetition(1, true);
        service.getCriteriaResultsForCompetitor(1, 10, true);

        Timestamp cutoff = Timestamp.from(closed);
        verify(scoringDashboardQuery).findHistoryForCompetition(1, cutoff);
        verify(scoringDashboardQuery).findLatestPerCompetitorAndCriterion(1, cutoff);
        verify(scoringDashboardQuery).findLatestPerCriterionForCompetitor(1, 10, cutoff);
    }

    @Test
    void withChecksClosedBeforeTheEndTheCutoffIsTheEnd() {
        ScoringCompetition competition = unpublished();
        competition.setAgentScoringClosedAt(END.toInstant().minusSeconds(60));
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition));
        when(checkSetup.competitionHasChecks(1)).thenReturn(true);
        when(competitorLookup.findByCompetitionId(1)).thenReturn(List.of());

        service.getDashboard(1, true);

        verify(scoringDashboardQuery).findHistoryForCompetition(1, END);
    }

    @Test
    void withChecksThePublicStillStopsAtTheShowtime() {
        when(competitionLookup.findById(1)).thenReturn(Optional.of(unpublished()));
        when(competitorLookup.findByCompetitionId(1)).thenReturn(List.of());

        service.getDashboard(1, false);

        verify(scoringDashboardQuery).findHistoryForCompetition(1, SHOWTIME);
    }

    @Test
    void getDashboardThrowsWhenCompetitionMissing() {
        when(competitionLookup.findById(404)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.getDashboard(404, true));
    }

    @Test
    void getCriteriaResultsForCompetitionAggregatesLatestPerCompetitor() {
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition()));
        when(competitorLookup.findByCompetitionId(1)).thenReturn(List.of(competitor(10, "alice")));
        ScoringCriterion criterionA = ScoringCriterion.builder().id(100).name("ssh").totalPoints(5.0).build();
        ScoringCriterion criterionB = ScoringCriterion.builder().id(101).name("ftp").totalPoints(5.0).build();
        when(competitionCriterionRepository.findCriteriaForCompetition(1)).thenReturn(List.of(criterionA, criterionB));

        ScoringHistoryEntry latestA = ScoringHistoryEntry.builder()
            .competitorId(10).scoringCriterionId(100).scoringCriterionName("ssh").pointsGiven(4.0).build();
        when(scoringDashboardQuery.findLatestPerCompetitorAndCriterion(1, END)).thenReturn(List.of(latestA));

        CompetitionScoringCriteriaResults results = service.getCriteriaResultsForCompetition(1, true);

        CompetitorCriteriaResults aliceResults = results.getCompetitors().iterator().next();
        assertEquals(2, aliceResults.getCriteria().size());
        CriterionResult sshResult = aliceResults.getCriteria().stream()
            .filter(r -> r.getCriterionId() == 100).findFirst().orElseThrow();
        assertEquals(4.0, sshResult.getPoints());
        assertEquals(5.0, sshResult.getTotalPoints());
        CriterionResult ftpResult = aliceResults.getCriteria().stream()
            .filter(r -> r.getCriterionId() == 101).findFirst().orElseThrow();
        assertEquals(0.0, ftpResult.getPoints());
    }

    @Test
    void getCriteriaResultsForCompetitionThrowsForbiddenWhenScoresUnpublishedAndViewerNotAdmin() {
        ScoringCompetition unpublished = ScoringCompetition.builder()
            .id(1).publishScores(false)
            .startTime(Timestamp.from(Instant.parse("2026-04-06T09:00:00Z")))
            .endTime(Timestamp.from(Instant.parse("2026-04-06T18:00:00Z")))
            .build();
        when(competitionLookup.findById(1)).thenReturn(Optional.of(unpublished));

        assertThrows(ForbiddenException.class, () -> service.getCriteriaResultsForCompetition(1, false));
    }

    @Test
    void getCriteriaResultsForCompetitorReturnsZeroForMissingCriteria() {
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition()));
        when(competitorLookup.findById(10)).thenReturn(Optional.of(competitor(10, "alice")));
        when(competitorLookup.isCompetitorInCompetition(1, 10)).thenReturn(true);
        ScoringCriterion criterion = ScoringCriterion.builder().id(100).name("ssh").totalPoints(5.0).build();
        when(competitionCriterionRepository.findCriteriaForCompetition(1)).thenReturn(List.of(criterion));
        when(scoringDashboardQuery.findLatestPerCriterionForCompetitor(1, 10, END)).thenReturn(List.of());

        CompetitorCriteriaResults result = service.getCriteriaResultsForCompetitor(1, 10, true);

        assertEquals(1, result.getCriteria().size());
        assertEquals(0.0, result.getCriteria().iterator().next().getPoints());
        assertEquals(5.0, result.getCriteria().iterator().next().getTotalPoints());
    }

    @Test
    void getCriteriaResultsForCompetitorThrowsWhenCompetitorMissing() {
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition()));
        when(competitorLookup.findById(404)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.getCriteriaResultsForCompetitor(1, 404, true));
    }

    @Test
    void getCriteriaResultsForCompetitorRefusesCompetitorOutsideTheCompetition() {
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition()));
        when(competitorLookup.findById(20)).thenReturn(Optional.of(competitor(20, "bob")));
        when(competitorLookup.isCompetitorInCompetition(1, 20)).thenReturn(false);

        EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
            () -> service.getCriteriaResultsForCompetitor(1, 20, true));
        assertEquals("Competitor 20 is not assigned to competition 1", ex.getMessage());
    }

    @Test
    void recordedByIsShownOnlyToViewersWhoSeeUnpublishedResults() {
        when(competitionLookup.findById(1)).thenReturn(Optional.of(competition()));
        when(competitorLookup.findById(10)).thenReturn(Optional.of(competitor(10, "alice")));
        when(competitorLookup.isCompetitorInCompetition(1, 10)).thenReturn(true);
        ScoringCriterion criterion = ScoringCriterion.builder().id(100).name("ssh").totalPoints(5.0).build();
        when(competitionCriterionRepository.findCriteriaForCompetition(1)).thenReturn(List.of(criterion));
        ScoringHistoryEntry entry = ScoringHistoryEntry.builder()
            .competitorId(10).scoringCriterionId(100).pointsGiven(4.0).addedByUsername("scorer1").build();
        when(scoringDashboardQuery.findLatestPerCriterionForCompetitor(1, 10, END)).thenReturn(List.of(entry));

        CriterionResult forAdmin = service.getCriteriaResultsForCompetitor(1, 10, true).getCriteria().iterator().next();
        CriterionResult forPublic = service.getCriteriaResultsForCompetitor(1, 10, false).getCriteria().iterator().next();

        assertEquals("scorer1", forAdmin.getRecordedBy());
        assertEquals(null, forPublic.getRecordedBy());
        assertEquals(4.0, forPublic.getPoints());
    }
}
