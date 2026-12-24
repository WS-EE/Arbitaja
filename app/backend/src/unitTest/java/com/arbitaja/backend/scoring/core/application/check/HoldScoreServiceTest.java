package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.model.ScoreHold;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckRun;
import com.arbitaja.backend.scoring.core.domain.model.check.MatchRule;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.domain.model.check.Transport;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckRunRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreHoldRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HoldScoreServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-12T20:00:00Z");
    private static final Instant END = Instant.parse("2026-12-12T18:00:00Z");

    @Mock
    private ScoreRecordingRules rules;
    @Mock
    private CheckSetupRepositoryPort setup;
    @Mock
    private CheckRunRepositoryPort runs;
    @Mock
    private ScoreHoldRepositoryPort holds;
    @Mock
    private ScoringHistoryRepositoryPort history;
    @Mock
    private ScoringUserLookupPort userLookup;
    @Mock
    private ScoringAuditPort audit;
    @Mock
    private ScoreLockPort scoreLocks;

    private HoldScoreService service;
    private ScoringCompetition competition;
    private final ScoringCriterion criterion = ScoringCriterion.builder().id(9).name("Web works").totalPoints(2.0)
        .manual(false).build();
    private final ScoringCheck check = ScoringCheck.builder().id(5).competitionId(3).criterionId(9).scriptId(2)
        .targetHostId(4).transport(Transport.SSH).matchRule(MatchRule.EXIT_CODE).timeoutSeconds(30).build();

    @BeforeEach
    void setUp() {
        service = new HoldScoreService(rules, setup, runs, holds, scoreLocks, history, new AgentScores(history), userLookup, audit,
            Clock.fixed(NOW, ZoneOffset.UTC));
        // The shared checks run for real, against the stubbed lookups below.
        org.mockito.Mockito.when(rules.personScore(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenCallRealMethod();
        competition = ScoringCompetition.builder().id(3).name("Final")
            .startTime(Timestamp.from(END.minusSeconds(8 * 3600))).endTime(Timestamp.from(END))
            .publishScores(false).build();
        when(userLookup.findUserId("judge1")).thenReturn(Optional.of(20));
        when(rules.competitionForScoring(3)).thenAnswer(invocation -> competition);
        when(rules.linkedCriterion(3, 9)).thenReturn(criterion);
        when(setup.findCheckOfCriterion(3, 9)).thenReturn(Optional.of(check));
        when(history.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(holds.holdIfNotHeld(eq(3), eq(7), eq(9), eq(20), any()))
            .thenReturn(true);
        when(holds.findOpen(3, 7, 9)).thenReturn(Optional.of(
            ScoreHold.builder().id(11).heldByUsername("judge1").heldAt(NOW).build()));
    }

    @Test
    void setPointsRecordsAsTheJudgeAndHoldsAfterTheEndTime() {
        var held = service.setPoints(3, 7, 9, 1.5, null, null, "judge1");

        assertEquals(1.5, held.entry().getPointsGiven());
        assertEquals(20, held.entry().getAddedByUserId());
        assertNull(held.entry().getScoringCheckId());
        verify(holds).holdIfNotHeld(3, 7, 9, 20, NOW);
        verify(audit).record(eq(ScoringAuditAction.SCORE_HELD), eq(3), anyMap());
    }

    @Test
    void setPointsLocksBeforeItReadsTheRunAndSaves() {
        // spec 0040: an agent batch waits for the score and its hold, and one before it has stored its run
        UUID runId = UUID.randomUUID();
        when(runs.find(5, 7)).thenReturn(Optional.of(CheckRun.builder().runId(runId).agentId(1).points(2.0).build()));

        service.setPoints(3, 7, 9, 1.5, runId, null, "judge1");

        InOrder order = inOrder(scoreLocks, rules, runs, history, holds);
        order.verify(scoreLocks).lock(3, 7, 9);
        order.verify(rules).competitionForScoring(3);
        order.verify(runs).find(5, 7);
        order.verify(history).save(any());
        order.verify(holds).holdIfNotHeld(3, 7, 9, 20, NOW);
    }

    @Test
    void releaseLocksBeforeItReadsTheHoldAndRecordsTheRun() {
        when(holds.findOpen(3, 7, 9)).thenReturn(Optional.of(ScoreHold.builder().id(11).build()));
        when(runs.find(5, 7)).thenReturn(Optional.of(CheckRun.builder().agentId(1).points(2.0).build()));
        when(setup.findAgent(3, 1)).thenReturn(Optional.of(ScoringAgent.builder().id(1).userId(50).build()));

        service.release(3, 7, 9, "judge1");

        InOrder order = inOrder(scoreLocks, rules, holds, history);
        order.verify(scoreLocks).lock(3, 7, 9);
        order.verify(rules).competitionForScoring(3);
        order.verify(holds).findOpen(3, 7, 9);
        order.verify(history).save(any());
    }

    @Test
    void setPointsNeedsACheckAndOpenAgentScoring() {
        when(setup.findCheckOfCriterion(3, 9)).thenReturn(Optional.empty());
        assertThrows(EntityNotFoundException.class, () -> service.setPoints(3, 7, 9, 1.0, null, null, "judge1"));

        when(setup.findCheckOfCriterion(3, 9)).thenReturn(Optional.of(check));
        competition.setAgentScoringClosedAt(NOW.minusSeconds(1));
        assertThrows(StateConflictException.class, () -> service.setPoints(3, 7, 9, 1.0, null, null, "judge1"));

        competition.setAgentScoringClosedAt(null);
        competition.setPublishScores(true);
        assertThrows(StateConflictException.class, () -> service.setPoints(3, 7, 9, 1.0, null, null, "judge1"));
        verify(history, never()).save(any());
    }

    @Test
    void releaseRecordsTheLatestRunAtOnceAsTheAgentWhenItDiffers() {
        when(holds.findOpen(3, 7, 9)).thenReturn(Optional.of(ScoreHold.builder().id(11).heldByUsername("judge1").build()));
        when(runs.find(5, 7)).thenReturn(Optional.of(CheckRun.builder().agentId(1).points(2.0).stdout("ok").build()));
        when(setup.findAgent(3, 1)).thenReturn(Optional.of(ScoringAgent.builder().id(1).userId(50).build()));
        when(history.findCurrent(3, 7, 9)).thenReturn(Optional.of(ScoringHistoryEntry.builder().pointsGiven(1.5).build()));

        ScoringHistoryEntry recorded = service.release(3, 7, 9, "judge1");

        verify(holds).release(11, 20, NOW);
        assertEquals(2.0, recorded.getPointsGiven());
        assertEquals(50, recorded.getAddedByUserId());
        assertEquals(5, recorded.getScoringCheckId());
        ArgumentCaptor<java.util.Map<String, Object>> details = ArgumentCaptor.captor();
        verify(audit).record(eq(ScoringAuditAction.SCORE_RELEASED), eq(3), details.capture());
        assertEquals(2.0, details.getValue().get("recorded_points"));
    }

    @Test
    void releaseRecordsNothingWhenTheRunAgrees() {
        when(holds.findOpen(3, 7, 9)).thenReturn(Optional.of(ScoreHold.builder().id(11).build()));
        when(runs.find(5, 7)).thenReturn(Optional.of(CheckRun.builder().agentId(1).points(2.0).build()));
        when(setup.findAgent(3, 1)).thenReturn(Optional.of(ScoringAgent.builder().id(1).userId(50).build()));
        when(history.findCurrent(3, 7, 9)).thenReturn(Optional.of(ScoringHistoryEntry.builder().pointsGiven(2.0).build()));

        assertNull(service.release(3, 7, 9, "judge1"));
        verify(history, never()).save(any());
    }

    @Test
    void releaseWithoutAHoldIsNotFoundAndWhilePublishedIsAConflict() {
        when(holds.findOpen(3, 7, 9)).thenReturn(Optional.empty());
        assertThrows(EntityNotFoundException.class, () -> service.release(3, 7, 9, "judge1"));
        competition.setPublishScores(true);
        assertThrows(StateConflictException.class, () -> service.release(3, 7, 9, "judge1"));
        verify(holds, never()).release(any(), any(), any());
    }

    @Test
    void setPointsKeepsTheShownRunsOutputAndTheReason() {
        UUID shown = UUID.randomUUID();
        Instant started = NOW.minusSeconds(30);
        when(runs.find(5, 7)).thenReturn(Optional.of(CheckRun.builder().runId(shown).agentId(1).points(2.0)
            .stdout("200 OK").stderr("warning: slow").startedAt(started).build()));

        var held = service.setPoints(3, 7, 9, 1.0, shown, "  page loads but is wrong ", "judge1");

        assertEquals("200 OK", held.entry().getResult());
        assertEquals("warning: slow", held.entry().getResultStderr());
        assertEquals(shown, held.entry().getCheckRunId());
        assertEquals(started, held.entry().getCheckRunStartedAt());
        assertEquals("page loads but is wrong", held.entry().getReason());
    }

    @Test
    void setPointsForARunThatIsNoLongerTheLatestIsAConflict() {
        when(runs.find(5, 7)).thenReturn(Optional.of(CheckRun.builder().runId(UUID.randomUUID()).build()));

        StateConflictException ex = assertThrows(StateConflictException.class,
            () -> service.setPoints(3, 7, 9, 1.0, UUID.randomUUID(), null, "judge1"));
        assertEquals("A newer run arrived for this check. Look at its output and set the points again.", ex.getMessage());
        verify(history, never()).save(any());
    }

    @Test
    void setPointsWithoutARunKeepsNoOutput() {
        var held = service.setPoints(3, 7, 9, 1.0, null, null, "judge1");

        assertNull(held.entry().getResult());
        assertNull(held.entry().getCheckRunId());
    }
}
