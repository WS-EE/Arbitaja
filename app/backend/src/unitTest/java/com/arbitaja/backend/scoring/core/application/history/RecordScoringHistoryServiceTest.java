package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.application.check.PersonScoreHolds;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetitor;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.in.history.RecordScoringHistoryUseCase;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreHoldRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoringCheckLookupPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.CompetitionScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.ScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitorLookupPort;
import com.arbitaja.backend.scoring.core.port.out.security.ScoringPermissionGatewayPort;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecordScoringHistoryServiceTest {

    @Mock
    private ScoringCompetitionLookupPort competitionLookup;

    @Mock
    private ScoringCompetitorLookupPort competitorLookup;

    @Mock
    private ScoringCriterionRepositoryPort scoringCriterionRepository;

    @Mock
    private CompetitionScoringCriterionRepositoryPort competitionCriterionRepository;

    @Mock
    private ScoringHistoryRepositoryPort scoringHistoryRepository;

    @Mock
    private ScoringPermissionGatewayPort permissionGateway;

    @Mock
    private ScoringUserLookupPort userLookup;

    @Mock
    private ScoringAuditPort audit;

    @Mock
    private ScoringCheckLookupPort checkLookup;

    @Mock
    private ScoreHoldRepositoryPort holdRepository;

    @Mock
    private ScoreLockPort scoreLocks;

    private RecordScoringHistoryService service;

    private final Instant fixedNow = Instant.parse("2026-04-06T12:00:00Z");

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);
        ScoreRecordingRules rules = new ScoreRecordingRules(
            competitionLookup, competitorLookup, scoringCriterionRepository, competitionCriterionRepository);
        service = new RecordScoringHistoryService(
            rules, scoringHistoryRepository, permissionGateway, userLookup, audit,
            new PersonScoreHolds(checkLookup, holdRepository, audit), scoreLocks, fixedClock);
        lenient().when(competitionCriterionRepository.isLinked(1, 3)).thenReturn(true);
        lenient().when(permissionGateway.userHasPermissions(eq("scorer"),
            eq(new ScoringPermissionCode[]{ScoringPermissionCode.RECORD_SCORING_RESULTS}), eq(1))).thenReturn(true);
    }

    private RecordScoringHistoryUseCase.RecordScoringCommand command(double points) {
        return RecordScoringHistoryUseCase.RecordScoringCommand.builder()
            .competitionId(1)
            .competitorId(2)
            .scoringCriterionId(3)
            .points(points)
            .recordedByUserId(7)
            .recordedByUsername("scorer")
            .build();
    }

    @Test
    void refusesKeyLimitedToAnotherCompetition() {
        RecordScoringHistoryUseCase.RecordScoringCommand command = command(5);
        command.setCompetitionLimit(2);

        assertThrows(ForbiddenException.class, () -> service.recordScore(command));
        verify(scoringHistoryRepository, never()).save(any());
    }

    @Test
    void refusesUserWithoutRecordPermissionInTheCompetition() {
        RecordScoringHistoryUseCase.RecordScoringCommand command = command(5);
        command.setRecordedByUsername("viewer");

        assertThrows(ForbiddenException.class, () -> service.recordScore(command));
        verify(competitionLookup, never()).findForScoring(any());
    }

    private ScoringCompetition activeCompetition() {
        return ScoringCompetition.builder()
            .id(1)
            .name("Final")
            .startTime(Timestamp.from(fixedNow.minusSeconds(3600)))
            .endTime(Timestamp.from(fixedNow.plusSeconds(3600)))
            .build();
    }

    @Test
    void recordScorePersistsEntryWithProvidedClock() {
        ScoringCriterion criterion = ScoringCriterion.builder().id(3).name("ssh").totalPoints(10.0).build();
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(activeCompetition()));
        when(scoringCriterionRepository.findById(3)).thenReturn(Optional.of(criterion));
        when(competitorLookup.findById(2)).thenReturn(Optional.of(ScoringCompetitor.builder().id(2).build()));
        when(competitorLookup.isCompetitorInCompetition(1, 2)).thenReturn(true);
        when(scoringHistoryRepository.save(any(ScoringHistoryEntry.class))).thenAnswer(inv -> {
            ScoringHistoryEntry e = inv.getArgument(0);
            e.setId(99);
            return e;
        });

        ScoringHistoryEntry result = service.recordScore(command(5.0));

        assertEquals(99, result.getId());
        assertEquals(5.0, result.getPointsGiven());
        assertEquals(Timestamp.from(fixedNow), result.getCreatedAt());

        ArgumentCaptor<ScoringHistoryEntry> captor = ArgumentCaptor.forClass(ScoringHistoryEntry.class);
        verify(scoringHistoryRepository).save(captor.capture());
        assertEquals("ssh", captor.getValue().getScoringCriterionName());
    }

    @Test
    void recordScoreLocksTheCompetitorAndCriterionBeforeSavingAndHolding() {
        // spec 0040: an agent batch waits until the score and its hold are committed
        ScoringCriterion criterion = ScoringCriterion.builder().id(3).name("ssh").totalPoints(10.0).build();
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(activeCompetition()));
        when(scoringCriterionRepository.findById(3)).thenReturn(Optional.of(criterion));
        when(competitorLookup.findById(2)).thenReturn(Optional.of(ScoringCompetitor.builder().id(2).build()));
        when(competitorLookup.isCompetitorInCompetition(1, 2)).thenReturn(true);
        when(scoringHistoryRepository.save(any(ScoringHistoryEntry.class))).thenAnswer(inv -> inv.getArgument(0));
        when(checkLookup.existsForCriterion(1, 3)).thenReturn(true);

        service.recordScore(command(5.0));

        InOrder order = inOrder(scoreLocks, competitionLookup, scoringHistoryRepository, holdRepository);
        order.verify(scoreLocks).lock(1, 2, 3);
        order.verify(competitionLookup).findForScoring(1);
        order.verify(scoringHistoryRepository).save(any(ScoringHistoryEntry.class));
        order.verify(holdRepository).holdIfNotHeld(eq(1), eq(2), eq(3), eq(7), any());
    }

    @Test
    void recordScoreThrowsWhenCompetitionMissing() {
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.recordScore(command(5.0)));
        verify(scoringHistoryRepository, never()).save(any());
    }

    @Test
    void recordScoreThrowsWhenCriterionMissing() {
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(activeCompetition()));
        when(scoringCriterionRepository.findById(3)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.recordScore(command(5.0)));
    }

    @Test
    void recordScoreThrowsWhenPointsExceedTotal() {
        ScoringCriterion criterion = ScoringCriterion.builder().id(3).totalPoints(10.0).build();
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(activeCompetition()));
        when(scoringCriterionRepository.findById(3)).thenReturn(Optional.of(criterion));

        assertThrows(ValidationException.class, () -> service.recordScore(command(11.0)));
    }

    @Test
    void recordScoreThrowsWhenPointsAreNegative() {
        ScoringCriterion criterion = ScoringCriterion.builder().id(3).totalPoints(10.0).build();
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(activeCompetition()));
        when(scoringCriterionRepository.findById(3)).thenReturn(Optional.of(criterion));

        assertThrows(ValidationException.class, () -> service.recordScore(command(-1.0)));
    }

    @Test
    void recordScoreRefusesCriterionNotLinkedToTheCompetition() {
        ScoringCriterion criterion = ScoringCriterion.builder().id(3).totalPoints(10.0).build();
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(activeCompetition()));
        when(scoringCriterionRepository.findById(3)).thenReturn(Optional.of(criterion));
        when(competitionCriterionRepository.isLinked(1, 3)).thenReturn(false);

        EntityNotFoundException ex = assertThrows(EntityNotFoundException.class, () -> service.recordScore(command(5.0)));
        assertEquals("Scoring criterion 3 is not part of competition 1", ex.getMessage());
        verify(scoringHistoryRepository, never()).save(any());
    }

    @Test
    void recordScoreRefusesNegativePointsWhenCriterionHasNoTotal() {
        ScoringCriterion criterion = ScoringCriterion.builder().id(3).totalPoints(null).build();
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(activeCompetition()));
        when(scoringCriterionRepository.findById(3)).thenReturn(Optional.of(criterion));

        ValidationException ex = assertThrows(ValidationException.class, () -> service.recordScore(command(-50.0)));
        assertEquals("Points given can't be negative", ex.getMessage());
        verify(scoringHistoryRepository, never()).save(any());
    }

    @Test
    void recordScoreThrowsWhenCompetitorMissing() {
        ScoringCriterion criterion = ScoringCriterion.builder().id(3).totalPoints(10.0).build();
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(activeCompetition()));
        when(scoringCriterionRepository.findById(3)).thenReturn(Optional.of(criterion));
        when(competitorLookup.findById(2)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.recordScore(command(5.0)));
    }

    @Test
    void recordScoreThrowsWhenCompetitorNotInCompetition() {
        ScoringCriterion criterion = ScoringCriterion.builder().id(3).totalPoints(10.0).build();
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(activeCompetition()));
        when(scoringCriterionRepository.findById(3)).thenReturn(Optional.of(criterion));
        when(competitorLookup.findById(2)).thenReturn(Optional.of(ScoringCompetitor.builder().id(2).build()));
        when(competitorLookup.isCompetitorInCompetition(1, 2)).thenReturn(false);

        assertThrows(EntityNotFoundException.class, () -> service.recordScore(command(5.0)));
    }

    @Test
    void recordScoreThrowsWhenCompetitionNotActive() {
        ScoringCompetition expired = ScoringCompetition.builder()
            .id(1)
            .startTime(Timestamp.from(fixedNow.minusSeconds(7200)))
            .endTime(Timestamp.from(fixedNow.minusSeconds(3600)))
            .build();
        ScoringCriterion criterion = ScoringCriterion.builder().id(3).totalPoints(10.0).build();
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(expired));
        when(scoringCriterionRepository.findById(3)).thenReturn(Optional.of(criterion));
        when(competitorLookup.findById(2)).thenReturn(Optional.of(ScoringCompetitor.builder().id(2).build()));
        when(competitorLookup.isCompetitorInCompetition(1, 2)).thenReturn(true);

        assertThrows(ValidationException.class, () -> service.recordScore(command(5.0)));
    }

    private ScoringCompetition publishedCompetition() {
        return ScoringCompetition.builder()
            .id(1)
            .name("Final")
            .startTime(Timestamp.from(fixedNow.minusSeconds(3600)))
            .endTime(Timestamp.from(fixedNow.plusSeconds(3600)))
            .publishScores(true)
            .build();
    }

    @Test
    void recordScoreRefusesPublishedScores() {
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(publishedCompetition()));

        StateConflictException ex = assertThrows(StateConflictException.class, () -> service.recordScore(command(5.0)));
        assertEquals("Scores of competition 'Final' are published. Turn off Publish Scores before changing scores.",
            ex.getMessage());
        verify(scoringCriterionRepository, never()).findById(any());
        verify(scoringHistoryRepository, never()).save(any());
    }

    @Test
    void recordScoreInAppRefusesPublishedScores() {
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(publishedCompetition()));
        when(userLookup.findUserId("judge")).thenReturn(Optional.of(7));

        assertThrows(StateConflictException.class, () -> service.recordScoreInApp(
            new RecordScoringHistoryUseCase.AddScoreInAppCommand(1, 2, 3, 5.0, null, "judge")));
        verify(scoringHistoryRepository, never()).save(any());
        verify(audit, never()).record(any(), any(), any());
    }

    @Test
    void recordScoreInArchivedCompetitionKeepsArchivedMessage() {
        ScoringCompetition archived = ScoringCompetition.builder()
            .id(1).name("Final").publishScores(true).archivedAt(fixedNow).build();
        when(competitionLookup.findForScoring(1)).thenReturn(Optional.of(archived));

        StateConflictException ex = assertThrows(StateConflictException.class, () -> service.recordScore(command(5.0)));
        assertEquals("Competition is archived", ex.getMessage());
    }
}
