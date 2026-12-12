package com.arbitaja.backend.competition.core.application.purge;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionAuditAction;
import com.arbitaja.backend.competition.core.domain.model.Competition;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Spec 0024: the daily purge removes only what is past the retention, scoring before PAM before the competition. */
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
        service = new PurgeDeletedDataService(competitionRepository, competitorRepository, scoringPurge, accessPurge,
            audit, new DeletedDataRetention(90), Clock.fixed(NOW, ZoneOffset.UTC));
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
    void aDueCompetitionGoesInForeignKeyOrderAndIsAudited() {
        when(competitionRepository.findDeletedBefore(CUTOFF)).thenReturn(List.of(12));
        when(competitionRepository.findDeletedById(12))
            .thenReturn(Optional.of(Competition.builder().id(12).name("Noor meister 2025").build()));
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
        verify(audit).record(eq(CompetitionAuditAction.DELETED_DATA_PURGED), eq(null), details.capture());
        assertEquals(9L, details.getValue().get("deleted_score_row_count"));
        assertEquals(90, details.getValue().get("retention_days"));
    }
}
