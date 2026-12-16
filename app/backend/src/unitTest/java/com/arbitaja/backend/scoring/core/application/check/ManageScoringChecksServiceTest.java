package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.application.builtin.BuiltinAgentMaintenance;
import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.check.TargetHost;
import com.arbitaja.backend.scoring.core.port.in.check.ManageScoringChecksUseCase.HostCommand;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageScoringChecksServiceTest {

    @Mock
    private ScoreRecordingRules rules;
    @Mock
    private CheckSetupRepositoryPort setup;
    @Mock
    private ScoringAuditPort audit;
    @Mock
    private BuiltinAgentMaintenance builtinAgent;
    @InjectMocks
    private ManageScoringChecksService service;

    @BeforeEach
    void setUp() {
        when(rules.changeableCompetition(3)).thenReturn(ScoringCompetition.builder().id(3).name("Final").build());
        when(setup.findHosts(3)).thenReturn(List.of());
        when(setup.saveHost(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createHostTrimsTheName() {
        TargetHost saved = service.createHost(3, new HostCommand("  web1 ", "10.0.0.5", null));

        assertEquals("web1", saved.getName());
    }

    @Test
    void updateHostTrimsTheName() {
        when(setup.findHost(3, 8)).thenReturn(Optional.of(
            TargetHost.builder().id(8).competitionId(3).name("web1").address("10.0.0.5").build()));

        TargetHost saved = service.updateHost(3, 8, new HostCommand("web2\t", "10.0.0.6", null));

        assertEquals("web2", saved.getName());
    }
}
