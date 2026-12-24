package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.application.check.PersonScoreHolds;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.HistoryFilter;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryArchivePort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Spec 0024: corrections are append-only, deletes and restores follow the state rules, each is audited. */
@ExtendWith(MockitoExtension.class)
class ManageScoringHistoryServiceTest {

    private static final int COMPETITION = 7;
    private static final int SCORE = 100;
    private static final Instant NOW = Instant.parse("2026-04-06T12:00:00Z");
    private static final Timestamp SCORE_TIME = Timestamp.from(Instant.parse("2026-04-06T10:00:00Z"));

    @Mock private ScoreRecordingRules rules;
    @Mock private ScoringHistoryRepositoryPort historyRepository;
    @Mock private ScoringHistoryArchivePort archive;
    @Mock private ScoringUserLookupPort userLookup;
    @Mock private ScoringAuditPort audit;
    @Mock private PersonScoreHolds holds;
    @Mock private ScoreLockPort scoreLocks;

    private ManageScoringHistoryService service;

    @BeforeEach
    void setUp() {
        service = new ManageScoringHistoryService(rules, historyRepository, archive, userLookup,
            audit, holds, scoreLocks, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static ScoringCompetition competition(boolean published, Instant archivedAt) {
        return ScoringCompetition.builder().id(COMPETITION).name("Noor meister").publishScores(published)
            .archivedAt(archivedAt).build();
    }

    private static ScoringHistoryEntry row(int competitionId) {
        return ScoringHistoryEntry.builder().id(SCORE).competitionId(competitionId).competitorId(3)
            .scoringCriterionId(5).pointsGiven(4.0).createdAt(SCORE_TIME).build();
    }

    private void open() {
        when(rules.competition(COMPETITION)).thenReturn(competition(false, null));
        when(rules.competitionForScoring(COMPETITION)).thenReturn(competition(false, null));
    }

    @Test
    void aCorrectionIsANewRowWithTheOriginalTimeAndIsAudited() {
        open();
        when(historyRepository.findById(SCORE)).thenReturn(Optional.of(row(COMPETITION)));
        when(rules.criterion(5)).thenReturn(Optional.of(
            ScoringCriterion.builder().id(5).name("DNS").totalPoints(10.0).build()));
        when(userLookup.findUserId("judge")).thenReturn(Optional.of(42));
        when(historyRepository.saveCorrection(any())).thenAnswer(call -> {
            ScoringHistoryEntry saved = call.getArgument(0);
            return saved.toBuilder().id(101).build();
        });

        ScoringHistoryEntry correction = service.correct(COMPETITION, SCORE, 7.0, null, "judge");

        ArgumentCaptor<ScoringHistoryEntry> saved = ArgumentCaptor.forClass(ScoringHistoryEntry.class);
        verify(historyRepository).saveCorrection(saved.capture());
        assertEquals(SCORE, saved.getValue().getReplacesId());
        assertEquals(SCORE_TIME, saved.getValue().getCreatedAt());
        assertEquals(NOW, saved.getValue().getCorrectedAt());
        assertEquals(42, saved.getValue().getAddedByUserId());
        assertEquals(101, correction.getId());
        // spec 0040: an agent batch waits for the correction and its hold
        InOrder order = inOrder(scoreLocks, rules, historyRepository, holds);
        order.verify(scoreLocks).lock(COMPETITION, 3, 5);
        order.verify(rules).competitionForScoring(COMPETITION);
        order.verify(historyRepository).saveCorrection(any());
        order.verify(holds).holdIfChecked(any(ScoringCompetition.class), any(ScoringHistoryEntry.class), eq(NOW));
        verify(audit).record(eq(ScoringAuditAction.SCORE_CORRECTED), eq(COMPETITION), anyMap());
    }

    @Test
    void aReplacedRowCanNotBeCorrectedAgain() {
        open();
        when(historyRepository.findById(SCORE)).thenReturn(Optional.of(row(COMPETITION)));
        when(historyRepository.isReplaced(SCORE)).thenReturn(true);

        assertThrows(StateConflictException.class, () -> service.correct(COMPETITION, SCORE, 7.0, null, "judge"));
        verify(historyRepository, never()).saveCorrection(any());
        verifyNoInteractions(audit);
    }

    @Test
    void aCorrectionFollowsThePointsRule() {
        open();
        when(historyRepository.findById(SCORE)).thenReturn(Optional.of(row(COMPETITION)));
        when(rules.criterion(5)).thenReturn(Optional.of(
            ScoringCriterion.builder().id(5).name("DNS").totalPoints(10.0).build()));

        assertThrows(ValidationException.class, () -> service.correct(COMPETITION, SCORE, 11.0, null, "judge"));
        verify(historyRepository, never()).saveCorrection(any());
    }

    @Test
    void aRowOfAnotherCompetitionIsNotFound() {
        when(rules.competition(COMPETITION)).thenReturn(competition(false, null));
        when(historyRepository.findById(SCORE)).thenReturn(Optional.of(row(COMPETITION + 1)));

        assertThrows(EntityNotFoundException.class, () -> service.correct(COMPETITION, SCORE, 7.0, null, "judge"));
        assertThrows(EntityNotFoundException.class, () -> service.deleteOne(COMPETITION, SCORE, null, "admin"));
    }

    @Test
    void nothingChangesWhilePublishedOrArchived() {
        for (ScoringCompetition locked : List.of(competition(true, null), competition(true, NOW))) {
            when(rules.competition(COMPETITION)).thenReturn(locked);
            when(historyRepository.findById(SCORE)).thenReturn(Optional.of(row(COMPETITION)));

            assertThrows(StateConflictException.class, () -> service.correct(COMPETITION, SCORE, 7.0, null, "judge"));
            assertThrows(StateConflictException.class, () -> service.deleteOne(COMPETITION, SCORE, null, "admin"));
            assertThrows(StateConflictException.class,
                () -> service.deleteMatching(COMPETITION, HistoryFilter.none(), 1, "Noor meister", null, "admin"));
            assertThrows(StateConflictException.class, () -> service.restore(COMPETITION, List.of(SCORE), null, "admin"));
        }
        verifyNoInteractions(archive, audit);
        verify(historyRepository, never()).saveCorrection(any());
    }

    @Test
    void publicationDuringAWaitForAScoreOrHistoryRowStopsEveryChange() {
        when(rules.competition(COMPETITION)).thenReturn(competition(false, null));
        when(rules.competitionForScoring(COMPETITION)).thenReturn(competition(true, null));
        when(historyRepository.findById(SCORE)).thenReturn(Optional.of(row(COMPETITION)));
        when(archive.lockRows(COMPETITION, List.of(SCORE))).thenReturn(List.of(SCORE));
        when(archive.lockMatchingRows(COMPETITION, HistoryFilter.none())).thenReturn(List.of(SCORE));
        when(archive.lockDeletedChains(eq(COMPETITION), any())).thenReturn(List.of(SCORE));

        assertThrows(StateConflictException.class, () -> service.correct(COMPETITION, SCORE, 7.0, null, "judge"));
        assertThrows(StateConflictException.class, () -> service.deleteOne(COMPETITION, SCORE, null, "admin"));
        assertThrows(StateConflictException.class,
            () -> service.deleteMatching(COMPETITION, HistoryFilter.none(), 1, "Noor meister", null, "admin"));
        assertThrows(StateConflictException.class, () -> service.restore(COMPETITION, List.of(SCORE), null, "admin"));

        InOrder order = inOrder(scoreLocks, rules, archive);
        order.verify(scoreLocks).lock(COMPETITION, 3, 5);
        order.verify(rules).competitionForScoring(COMPETITION);
        order.verify(archive).lockRows(COMPETITION, List.of(SCORE));
        order.verify(rules).competitionForScoring(COMPETITION);
        order.verify(archive).lockMatchingRows(COMPETITION, HistoryFilter.none());
        order.verify(rules).competitionForScoring(COMPETITION);
        order.verify(archive).lockDeletedChains(eq(COMPETITION), any());
        order.verify(rules).competitionForScoring(COMPETITION);
        verify(historyRepository, never()).saveCorrection(any());
        verify(archive, never()).moveChainsToArchive(any(), any(), any(), any());
        verify(archive, never()).restoreFromArchive(any());
        verifyNoInteractions(audit);
    }

    @Test
    void deletingAReplacedRowIsRefused() {
        open();
        when(historyRepository.findById(SCORE)).thenReturn(Optional.of(row(COMPETITION)));
        when(archive.lockRows(COMPETITION, List.of(SCORE))).thenReturn(List.of());

        assertThrows(StateConflictException.class, () -> service.deleteOne(COMPETITION, SCORE, null, "admin"));
        verify(archive, never()).moveChainsToArchive(any(), any(), any(), any());
    }

    @Test
    void deletingByFilterChecksTheCountAndNeverTakesReplacedOrDeletedRows() {
        open();
        HistoryFilter asked = new HistoryFilter(3, null, null, null, true, true, null);
        when(archive.lockMatchingRows(eq(COMPETITION), any())).thenReturn(List.of(1, 2, 3));

        StateConflictException refused = assertThrows(StateConflictException.class,
            () -> service.deleteMatching(COMPETITION, asked, 2, "Noor meister", null, "admin"));

        assertEquals(true, refused.getMessage().contains("3"));
        verify(archive).lockMatchingRows(COMPETITION, new HistoryFilter(3, null, null, null, false, false, null));
        verify(archive, never()).moveChainsToArchive(any(), any(), any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void deletingByFilterMovesTheChainsAndIsAudited() {
        open();
        when(archive.lockMatchingRows(eq(COMPETITION), any())).thenReturn(List.of(1, 2));
        when(userLookup.findUserId("admin")).thenReturn(Optional.of(1));
        when(archive.moveChainsToArchive(eq(List.of(1, 2)), any(), eq(1), eq(NOW)))
            .thenReturn(List.of(row(COMPETITION), row(COMPETITION)));

        var deleted = service.deleteMatching(COMPETITION, HistoryFilter.none(), 2, "Noor meister", null, "admin");

        assertEquals(2, deleted.matched());
        verify(archive).recordBatch(eq(deleted.batchId()), eq(COMPETITION), eq(ManageScoringHistoryService.DELETED),
            anyMap(), eq(null), eq(1), eq(NOW), any());
        verify(audit).record(eq(ScoringAuditAction.SCORES_DELETED), eq(COMPETITION), anyMap());
    }

    @Test
    void restoringAnIdThatIsNotDeletedHereIsNotFound() {
        open();
        when(archive.lockDeletedChains(eq(COMPETITION), any())).thenReturn(List.of(SCORE));

        assertThrows(EntityNotFoundException.class, () -> service.restore(COMPETITION, List.of(SCORE, 999), null, "admin"));
        verify(archive, never()).restoreFromArchive(any());
        verifyNoInteractions(audit);
    }

    @Test
    void aReasonIsTrimmedAndKeptOnTheBatchAndInTheAudit() {
        open();
        when(archive.lockMatchingRows(eq(COMPETITION), any())).thenReturn(List.of(1));
        when(userLookup.findUserId("admin")).thenReturn(Optional.of(1));
        when(archive.moveChainsToArchive(eq(List.of(1)), any(), eq(1), eq(NOW))).thenReturn(List.of(row(COMPETITION)));

        service.deleteMatching(COMPETITION, HistoryFilter.none(), 1, "Noor meister", "  test run by mistake ", "admin");

        verify(archive).recordBatch(any(), eq(COMPETITION), eq(ManageScoringHistoryService.DELETED), anyMap(),
            eq("test run by mistake"), eq(1), eq(NOW), any());
        verify(audit).record(eq(ScoringAuditAction.SCORES_DELETED), eq(COMPETITION),
            org.mockito.ArgumentMatchers.argThat(details -> "test run by mistake".equals(details.get("reason"))));
    }

    @Test
    void aReasonLongerThan500CharactersIsRefused() {
        assertThrows(ValidationException.class,
            () -> service.deleteOne(COMPETITION, SCORE, "x".repeat(501), "admin"));
        verifyNoInteractions(audit);
    }
}
