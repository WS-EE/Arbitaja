package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckRun;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentScoresTest {

    private static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");

    @Mock
    private ScoringHistoryRepositoryPort history;

    private final ScoringCriterion criterion = ScoringCriterion.builder().id(9).name("Web works").totalPoints(2.0).build();
    private final ScoringCheck check = ScoringCheck.builder().id(5).criterionId(9).targetHostId(4).build();

    @Test
    void anAgentScoreKeepsStdoutStderrAndTheRun() {
        UUID runId = UUID.randomUUID();
        CheckRun run = CheckRun.builder().runId(runId).points(2.0).stdout("200 OK").stderr("curl: slow")
            .startedAt(NOW.minusSeconds(5)).build();
        when(history.findCurrent(3, 7, 9)).thenReturn(Optional.empty());
        when(history.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ScoringHistoryEntry saved = new AgentScores(history).recordIfChanged(3, 7, criterion, check, 2.0, 50, run, NOW)
            .orElseThrow();

        assertEquals("200 OK", saved.getResult());
        assertEquals("curl: slow", saved.getResultStderr());
        assertEquals(runId, saved.getCheckRunId());
        assertEquals(NOW.minusSeconds(5), saved.getCheckRunStartedAt());
        assertEquals(NOW, saved.getCreatedAt().toInstant());
        assertEquals(5, saved.getScoringCheckId());
    }

    @Test
    void nothingIsRecordedWhenThePointsAreUnchanged() {
        when(history.findCurrent(3, 7, 9)).thenReturn(Optional.of(ScoringHistoryEntry.builder().pointsGiven(2.0).build()));

        assertTrue(new AgentScores(history).recordIfChanged(3, 7, criterion, check, 2.0, 50,
            CheckRun.builder().build(), NOW).isEmpty());
        verify(history, never()).save(any());
    }
}
