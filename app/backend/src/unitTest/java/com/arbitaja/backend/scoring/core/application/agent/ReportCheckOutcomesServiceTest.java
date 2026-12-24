package com.arbitaja.backend.scoring.core.application.agent;

import com.arbitaja.backend.scoring.core.application.check.AgentScores;
import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.ScoreHold;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.domain.model.check.AgentMode;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckRun;
import com.arbitaja.backend.scoring.core.domain.model.check.MatchRule;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.domain.model.check.Transport;
import com.arbitaja.backend.scoring.core.port.in.agent.AgentRequest;
import com.arbitaja.backend.scoring.core.port.in.agent.ReportCheckOutcomesUseCase.ReportedOutcome;
import com.arbitaja.backend.scoring.core.port.in.agent.ReportCheckOutcomesUseCase.Result;
import com.arbitaja.backend.scoring.core.port.in.agent.ReportCheckOutcomesUseCase.Status;
import com.arbitaja.backend.scoring.core.port.out.check.CheckRunRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreHoldRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort.ScoreKey;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.security.ScoringPermissionGatewayPort;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReportCheckOutcomesServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-12T20:00:00Z");
    private static final Instant END = Instant.parse("2026-12-12T18:00:00Z");

    @Mock
    private ScoringPermissionGatewayPort permissions;
    @Mock
    private CheckSetupRepositoryPort setup;
    @Mock
    private CheckRunRepositoryPort runs;
    @Mock
    private ScoreHoldRepositoryPort holds;
    @Mock
    private ScoreRecordingRules rules;
    @Mock
    private ScoringHistoryRepositoryPort history;
    @Mock
    private ScoreLockPort scoreLocks;

    private ReportCheckOutcomesService service;
    private List<ScoringCheck> checks;
    private ScoringCompetition competition;
    private final ScoringAgent agent = ScoringAgent.builder().id(1).competitionId(3).name("lab").userId(50)
        .enabled(true).roundIntervalSeconds(120).concurrency(8).build();
    private final ScoringCriterion criterion = ScoringCriterion.builder().id(9).name("Web works").totalPoints(2.0)
        .manual(false).build();
    private final ScoringCheck check = ScoringCheck.builder().id(5).competitionId(3).criterionId(9).scriptId(2)
        .targetHostId(4).transport(Transport.SSH).matchRule(MatchRule.EXIT_CODE).timeoutSeconds(30).build();
    private final AgentRequest request = new AgentRequest(50, "agent-3-lab", 3, "10.0.0.1", "arbitaja-agent/1");

    @BeforeEach
    void setUp() {
        var agentRequests = new AgentRequests(setup, rules, permissions, Clock.fixed(NOW, ZoneOffset.UTC));
        service = new ReportCheckOutcomesService(agentRequests, setup, runs, holds, rules, new AgentScores(history), history,
            scoreLocks);
        competition = ScoringCompetition.builder().id(3).name("Final")
            .startTime(Timestamp.from(END.minusSeconds(8 * 3600))).endTime(Timestamp.from(END))
            .publishScores(false).build();
        when(setup.findAgentByUser(request.userId())).thenReturn(Optional.of(agent));
        when(permissions.userHasPermissions(any(), any(), anyInt())).thenReturn(true);
        when(setup.findAgents(3)).thenReturn(List.of(agent));
        when(rules.competitionForScoring(3)).thenAnswer(invocation -> competition);
        checks = new ArrayList<>(List.of(check));
        when(setup.findCheckCriteria(3)).thenAnswer(invocation -> checks.stream()
            .collect(Collectors.toMap(ScoringCheck::getId, ScoringCheck::getCriterionId)));
        when(setup.findChecks(3)).thenAnswer(invocation -> checks);
        when(setup.findMemberships(3)).thenReturn(List.of(new CheckSetupRepositoryPort.Membership(7, null)));
        when(rules.checkableCriteria(3)).thenAnswer(invocation -> new HashMap<>(Map.of(9, criterion)));
        when(runs.findExistingRunIds(any())).thenReturn(Set.of());
        when(history.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static ReportedOutcome outcome(String outcome) {
        return ReportedOutcome.builder().runId(UUID.randomUUID()).checkId(5).competitorId(7)
            .startedAt(NOW.minusSeconds(5)).durationMs(300).outcome(outcome).stdout("ok\n").stderr("").build();
    }

    private Result report(ReportedOutcome outcome) {
        return service.report(request, List.of(outcome)).getFirst();
    }

    @Test
    void passRecordsTheTotalAsTheAgentWithCheckHostAndOutputAfterTheEndTime() {
        assertEquals(Status.RECORDED, report(outcome("pass")).status());

        ArgumentCaptor<ScoringHistoryEntry> row = ArgumentCaptor.forClass(ScoringHistoryEntry.class);
        verify(history).save(row.capture());
        assertEquals(2.0, row.getValue().getPointsGiven());
        assertEquals(50, row.getValue().getAddedByUserId());
        assertEquals(5, row.getValue().getScoringCheckId());
        assertEquals(4, row.getValue().getScoringHostId());
        assertEquals("ok\n", row.getValue().getResult());
        verify(runs).saveLatest(any(CheckRun.class));
    }

    @Test
    void failRecordsZeroAndErrorRecordsNothing() {
        assertEquals(Status.RECORDED, report(outcome("fail")).status());
        assertEquals(Status.UNCHANGED, report(outcome("error")).status());
        ArgumentCaptor<ScoringHistoryEntry> row = ArgumentCaptor.forClass(ScoringHistoryEntry.class);
        verify(history).save(row.capture());
        assertEquals(0.0, row.getValue().getPointsGiven());
    }

    @Test
    void theSamePointsAgainAppendNothing() {
        when(history.findCurrentInCompetition(3)).thenReturn(List.of(ScoringHistoryEntry.builder()
            .competitorId(7).scoringCriterionId(9).pointsGiven(2.0).build()));

        assertEquals(Status.UNCHANGED, report(outcome("pass")).status());
        verify(history, never()).save(any());
        verify(runs).saveLatest(any());
    }

    @Test
    void aHeldCriterionStoresTheRunButRecordsNothing() {
        when(holds.findOpenInCompetition(3)).thenReturn(List.of(ScoreHold.builder()
            .competitorId(7).criterionId(9).heldByUsername("judge1").build()));

        Result result = report(outcome("pass"));

        assertEquals(Status.HELD, result.status());
        assertEquals("Held by judge1", result.message());
        verify(runs).saveLatest(any());
        verify(history, never()).save(any());
    }

    @Test
    void publishedScoresStoreTheRunButRecordNothing() {
        competition.setPublishScores(true);

        assertEquals(Status.UNCHANGED, report(outcome("pass")).status());
        verify(runs).saveLatest(any());
        verify(history, never()).save(any());
    }

    @Test
    void publicationOrClosureAfterAuthorizationAppliesToTheWaitingReport() {
        ScoringCompetition current = ScoringCompetition.builder().id(3).startTime(competition.getStartTime())
            .endTime(competition.getEndTime()).publishScores(true).build();
        when(rules.competitionForScoring(3)).thenReturn(current);

        assertEquals(Status.UNCHANGED, report(outcome("pass")).status());
        current.setPublishScores(false);
        current.setAgentScoringClosedAt(NOW);
        assertEquals(Status.REFUSED, report(outcome("pass")).status());
        verify(runs, times(1)).saveLatest(any());
        verify(history, never()).save(any());
    }

    @Test
    void aReplayOrAnOlderRunChangesNothing() {
        ReportedOutcome replay = outcome("pass");
        when(runs.findExistingRunIds(any())).thenReturn(Set.of(replay.runId()));
        assertEquals(Status.UNCHANGED, report(replay).status());

        when(runs.findExistingRunIds(any())).thenReturn(Set.of());
        when(runs.findRunStarts(3)).thenReturn(List.of(new CheckRunRepositoryPort.RunStart(5, 7, NOW)));
        assertEquals(Status.UNCHANGED, report(outcome("fail")).status());

        verify(runs, never()).saveLatest(any());
        verify(history, never()).save(any());
    }

    @Test
    void refusalsAreOneByOneAndTheRestOfTheBatchCounts() {
        checks.add(check.toBuilder().id(6).agentMode(AgentMode.AGENT).agentId(2).build());
        ReportedOutcome otherAgents = outcome("pass").toBuilder().checkId(6).build();
        ReportedOutcome unknownCheck = outcome("pass").toBuilder().checkId(99).build();
        ReportedOutcome notEnrolled = outcome("pass").toBuilder().competitorId(8).build();

        List<Result> results = service.report(request, List.of(otherAgents, unknownCheck, notEnrolled, outcome("pass")));

        assertEquals(List.of(Status.REFUSED, Status.REFUSED, Status.REFUSED, Status.RECORDED),
            results.stream().map(Result::status).toList());
    }

    @Test
    void manualOrUnlinkedCriteriaAreRefused() {
        when(rules.checkableCriteria(3)).thenReturn(Map.of());
        assertEquals(Status.REFUSED, report(outcome("pass")).status());
        verify(runs, never()).saveLatest(any());
    }

    @Test
    void beforeTheStartAndAfterClosingOutcomesAreRefused() {
        competition.setStartTime(Timestamp.from(NOW.plusSeconds(60)));
        assertEquals(Status.REFUSED, report(outcome("pass")).status());

        competition.setStartTime(Timestamp.from(END.minusSeconds(3600)));
        competition.setAgentScoringClosedAt(NOW.minusSeconds(60));
        assertEquals(Status.REFUSED, report(outcome("pass")).status());
        verify(runs, never()).saveLatest(any());
    }

    @Test
    void aBatchIsCheckedWithOneQueryPerKindAndSeesItsOwnWrites() {
        ReportedOutcome first = outcome("pass");
        List<ReportedOutcome> batch = new ArrayList<>(List.of(first, first));
        for (int i = 0; i < 98; i++) {
            batch.add(outcome(i % 2 == 0 ? "fail" : "pass").toBuilder().startedAt(NOW.minusSeconds(4).plusMillis(i)).build());
        }

        List<Result> results = service.report(request, batch);

        // The repeated run id is a replay; later runs flip the points, so each one records.
        assertEquals(Status.RECORDED, results.get(0).status());
        assertEquals(Status.UNCHANGED, results.get(1).status());
        assertEquals(98, results.subList(2, 100).stream().filter(r -> r.status() == Status.RECORDED).count());
        verify(setup, times(1)).findCheckCriteria(3);
        verify(setup, times(1)).findAgents(3);
        verify(setup, times(1)).findChecks(3);
        verify(setup, times(1)).findMemberships(3);
        verify(rules, times(1)).checkableCriteria(3);
        verify(runs, times(1)).findExistingRunIds(any());
        verify(runs, times(1)).findRunStarts(3);
        verify(holds, times(1)).findOpenInCompetition(3);
        verify(history, times(1)).findCurrentInCompetition(3);
        verify(history, never()).findCurrent(any(), any(), any());
        verify(setup, never()).findCheck(any(), any());
        verify(runs, never()).find(any(), any());
        verify(holds, never()).findOpen(any(), any(), any());
        verify(scoreLocks, times(1)).lockAll(anyInt(), anyCollection());
        verify(scoreLocks, never()).lock(any(), any(), any());
    }

    @Test
    void theBatchLocksEveryCompetitorAndCriterionItNamesBeforeItReadsHoldsAndScores() {
        // spec 0040: a person's score being recorded is committed before the batch reads the holds
        checks.add(check.toBuilder().id(6).criterionId(10).build());
        ReportedOutcome unknownCheck = outcome("pass").toBuilder().checkId(99).build();
        ReportedOutcome noCompetitor = outcome("pass").toBuilder().competitorId(null).build();

        service.report(request, List.of(outcome("pass"), outcome("fail").toBuilder().checkId(6).build(),
            unknownCheck, noCompetitor));

        InOrder order = inOrder(setup, scoreLocks, rules, holds, history);
        order.verify(setup).findAgentByUser(request.userId());
        order.verify(setup).findCheckCriteria(3);
        order.verify(scoreLocks).lockAll(3, List.of(new ScoreKey(7, 9), new ScoreKey(7, 10)));
        order.verify(rules).competitionForScoring(3);
        order.verify(setup).findAgents(3);
        order.verify(setup).touchAgent(agent.getId(), NOW, request.agentVersion());
        order.verify(setup).findChecks(3);
        order.verify(setup).findMemberships(3);
        order.verify(holds).findOpenInCompetition(3);
        order.verify(history).findCurrentInCompetition(3);
    }

    @Test
    void aCheckCreatedWhileTheBatchWaitsHasNoScoreLock() {
        doAnswer(invocation -> {
            checks.add(check.toBuilder().id(6).build());
            return null;
        }).when(scoreLocks).lockAll(anyInt(), anyCollection());

        assertEquals(Status.REFUSED, report(outcome("pass").toBuilder().checkId(6).build()).status());
        verify(runs, never()).saveLatest(any());
        verify(history, never()).save(any());
    }

    @Test
    void moreThan100OutcomesAreRefusedAsAWhole() {
        List<ReportedOutcome> batch = Collections.nCopies(101, outcome("pass"));
        assertThrows(ValidationException.class, () -> service.report(request, batch));
        verify(setup, never()).findAgentByUser(any());
    }
}
