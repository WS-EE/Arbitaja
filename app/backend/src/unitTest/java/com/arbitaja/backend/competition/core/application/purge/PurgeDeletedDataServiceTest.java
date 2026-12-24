package com.arbitaja.backend.competition.core.application.purge;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionAuditAction;
import com.arbitaja.backend.competition.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.competition.core.domain.model.PurgeResult;
import com.arbitaja.backend.competition.core.port.out.audit.CompetitionAuditPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.competitor.CompetitorRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.purge.AccessDataPurgePort;
import com.arbitaja.backend.competition.core.port.out.purge.ScoringDataPurgePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Spec 0024: the daily purge removes only what is past the retention, scoring before PAM before the competition.
 * Spec 0041: each competition goes on its own, so one that fails doesn't keep the others. The steps run without
 * their transactions here; the E2E tests cover those.
 */
@ExtendWith(MockitoExtension.class)
class PurgeDeletedDataServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-12T03:30:00Z");
    private static final Instant CUTOFF = Instant.parse("2026-09-13T03:30:00Z");

    @Mock private CompetitionRepositoryPort competitionRepository;
    @Mock private CompetitorRepositoryPort competitorRepository;
    @Mock private ScoringDataPurgePort scoringPurge;
    @Mock private AccessDataPurgePort accessPurge;
    @Mock private CompetitionAuditPort audit;

    private PurgeDeletedDataService service;

    @BeforeEach
    void setUp() {
        PurgeDeletedDataSteps steps = new PurgeDeletedDataSteps(competitionRepository, competitorRepository,
            scoringPurge, accessPurge, audit);
        service = new PurgeDeletedDataService(competitionRepository, steps, new DeletedDataRetention(90),
            Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void theRetentionIsAtLeastOneDay() {
        assertThrows(IllegalArgumentException.class, () -> new DeletedDataRetention(0));
    }

    @Test
    void nothingDueMeansNoChangesAndNoAuditEntry() {
        when(competitionRepository.findDeletedBefore(CUTOFF)).thenReturn(List.of());

        PurgeResult result = service.purge();

        assertTrue(result.isEmpty());
        verify(scoringPurge).purgeDeletedScoresBefore(CUTOFF);
        verify(competitorRepository, never()).purgeUnused(any());
        verifyNoInteractions(accessPurge, audit);
    }

    @Test
    void aRestoredCompetitionIsSkippedEvenIfThePurgeAlreadySelectedIt() {
        when(competitionRepository.findDeletedBefore(CUTOFF)).thenReturn(List.of(12));
        when(competitionRepository.lockDeletedForPurge(12, CUTOFF)).thenReturn(Optional.empty());

        PurgeResult result = service.purge();

        assertTrue(result.isEmpty());
        assertTrue(result.failedCompetitionIds().isEmpty());
        verify(scoringPurge, never()).purgeCompetition(12);
        verify(competitionRepository, never()).purge(12);
        verifyNoInteractions(accessPurge, audit);
    }

    @Test
    void aDueCompetitionGoesInForeignKeyOrderAndIsAudited() {
        when(competitionRepository.findDeletedBefore(CUTOFF)).thenReturn(List.of(12));
        when(competitionRepository.lockDeletedForPurge(12, CUTOFF)).thenReturn(Optional.of("Noor meister 2025"));
        when(scoringPurge.purgeCompetition(12))
            .thenReturn(new ScoringDataPurgePort.PurgedScoring(40, List.of(5, 6), List.of(77)));
        when(competitionRepository.purge(12)).thenReturn(List.of(3, 4));
        when(competitorRepository.purgeUnused(any())).thenReturn(1L);
        when(scoringPurge.purgeUnusedCriteria(any())).thenReturn(2L);
        when(scoringPurge.purgeDeletedScoresBefore(CUTOFF)).thenReturn(9L);

        PurgeResult result = service.purge();

        InOrder order = inOrder(scoringPurge, accessPurge, competitionRepository, competitorRepository);
        order.verify(scoringPurge).purgeCompetition(12);
        order.verify(accessPurge).purgeCompetition(12, List.of(77));
        order.verify(competitionRepository).purge(12);
        order.verify(competitorRepository).purgeUnused(Set.of(3, 4));
        verify(scoringPurge).purgeUnusedCriteria(Set.of(5, 6));
        assertEquals(List.of("Noor meister 2025"), result.competitionNames());
        assertEquals(40, result.scores());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.forClass(Map.class);
        verify(audit, times(2)).record(eq(CompetitionAuditAction.DELETED_DATA_PURGED), eq(null), details.capture());
        assertEquals(List.of("Noor meister 2025"), details.getAllValues().get(0).get("competition_names"));
        assertEquals(40L, details.getAllValues().get(0).get("score_count"));
        assertEquals(9L, details.getAllValues().get(1).get("deleted_score_row_count"));
        assertEquals(1L, details.getAllValues().get(1).get("competitor_count"));
        assertEquals(90, details.getAllValues().get(1).get("retention_days"));
    }

    @Test
    void oneCompetitionThatFailsDoesNotKeepTheOthers() {
        when(competitionRepository.findDeletedBefore(CUTOFF)).thenReturn(List.of(12, 13, 14));
        for (int id : List.of(12, 13, 14)) {
            when(competitionRepository.lockDeletedForPurge(id, CUTOFF)).thenReturn(Optional.of("Cup " + id));
        }
        when(scoringPurge.purgeCompetition(12))
            .thenReturn(new ScoringDataPurgePort.PurgedScoring(1, List.of(), List.of()));
        when(scoringPurge.purgeCompetition(13)).thenThrow(new IllegalStateException("a row the purge doesn't know"));
        when(scoringPurge.purgeCompetition(14))
            .thenReturn(new ScoringDataPurgePort.PurgedScoring(2, List.of(), List.of()));
        when(competitionRepository.purge(anyInt())).thenReturn(List.of());

        PurgeResult result = service.purge();

        assertEquals(List.of("Cup 12", "Cup 14"), result.competitionNames());
        assertEquals(List.of(13), result.failedCompetitionIds());
        assertEquals(3, result.scores());
        verify(competitionRepository, never()).purge(13);
        verify(accessPurge, never()).purgeCompetition(eq(13), any());
        // one event per purged competition, none for the failed one, none for empty leftovers
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.forClass(Map.class);
        verify(audit, times(2)).record(eq(CompetitionAuditAction.DELETED_DATA_PURGED), eq(null), details.capture());
        assertEquals(List.of(List.of("Cup 12"), List.of("Cup 14")),
            details.getAllValues().stream().map(d -> d.get("competition_names")).toList());
        verify(scoringPurge).purgeDeletedScoresBefore(CUTOFF);
    }
}
