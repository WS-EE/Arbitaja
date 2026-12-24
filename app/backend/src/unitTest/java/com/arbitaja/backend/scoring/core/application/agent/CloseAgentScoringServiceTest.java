package com.arbitaja.backend.scoring.core.application.agent;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CloseAgentScoringServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-12T20:00:00Z");

    @Mock
    private ScoreRecordingRules rules;
    @Mock
    private CheckSetupRepositoryPort setup;
    @Mock
    private ScoringUserLookupPort userLookup;
    @Mock
    private ScoringAuditPort audit;

    private CloseAgentScoringService service;
    private ScoringCompetition competition;

    @BeforeEach
    void setUp() {
        service = new CloseAgentScoringService(rules, setup, userLookup, audit, Clock.fixed(NOW, ZoneOffset.UTC));
        competition = ScoringCompetition.builder().id(3).name("Final")
            .startTime(Timestamp.from(NOW.minusSeconds(8 * 3600))).endTime(Timestamp.from(NOW)).build();
        when(rules.competitionForRoutingChange(3)).thenAnswer(invocation -> { competition.assertNotArchived(); return competition; });
        when(userLookup.findUserId("org1")).thenReturn(Optional.of(30));
    }

    @Test
    void closesAtTheEndTimeAndAudits() {
        service.close(3, "org1");
        verify(setup).setAgentScoringClosed(3, NOW, 30);
        verify(audit).record(eq(ScoringAuditAction.AGENT_SCORING_CLOSED), eq(3), anyMap());
    }

    @Test
    void refusesBeforeTheEndTimeTwiceOrWhileArchived() {
        competition.setEndTime(Timestamp.from(NOW.plusSeconds(1)));
        assertThrows(StateConflictException.class, () -> service.close(3, "org1"));

        competition.setEndTime(Timestamp.from(NOW));
        competition.setAgentScoringClosedAt(NOW.minusSeconds(5));
        assertThrows(StateConflictException.class, () -> service.close(3, "org1"));

        competition.setAgentScoringClosedAt(null);
        competition.setArchivedAt(NOW);
        assertThrows(StateConflictException.class, () -> service.close(3, "org1"));
        verify(setup, never()).setAgentScoringClosed(any(), any(), any());
    }

    @Test
    void reopensOnlyWhenClosed() {
        assertThrows(StateConflictException.class, () -> service.reopen(3));

        competition.setAgentScoringClosedAt(NOW.minusSeconds(5));
        service.reopen(3);
        verify(setup).setAgentScoringClosed(3, null, null);
        verify(audit).record(eq(ScoringAuditAction.AGENT_SCORING_REOPENED), eq(3), anyMap());
    }
}
