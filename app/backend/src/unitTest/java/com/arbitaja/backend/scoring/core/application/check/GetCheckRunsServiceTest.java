package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.out.check.CheckRunRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreHoldRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetCheckRunsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");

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

    private GetCheckRunsService service;

    @BeforeEach
    void setUp() {
        service = new GetCheckRunsService(rules, setup, runs, holds, history, Clock.fixed(NOW, ZoneOffset.UTC));
        when(rules.competition(3)).thenReturn(ScoringCompetition.builder().id(3).name("Final").build());
    }

    @Test
    void viewersWhoSeeTheHistoryGetTheCurrentScores() {
        ScoringHistoryEntry held = ScoringHistoryEntry.builder().id(40).competitorId(7).scoringCriterionId(9)
            .pointsGiven(10.0).addedByUsername("mari").build();
        when(history.findCurrentInCompetition(3)).thenReturn(List.of(held));

        assertEquals(List.of(held), service.status(3, true).scores());
    }

    @Test
    void otherViewersGetNoScores() {
        assertNull(service.status(3, false).scores());
        verify(history, never()).findCurrentInCompetition(3);
    }
}
