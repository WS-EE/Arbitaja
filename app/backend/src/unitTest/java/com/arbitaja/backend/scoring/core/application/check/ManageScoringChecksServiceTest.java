package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.application.builtin.BuiltinAgentMaintenance;
import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.check.TargetHost;
import com.arbitaja.backend.scoring.core.port.in.check.ManageScoringChecksUseCase.CheckCommand;
import com.arbitaja.backend.scoring.core.port.in.check.ManageScoringChecksUseCase.HostCommand;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageScoringChecksServiceTest {

    @Mock
    private ScoreRecordingRules rules;
    @Mock
    private CheckSetupRepositoryPort setup;
    @Mock
    private ScoreLockPort scoreLocks;
    @Mock
    private ScoringAuditPort audit;
    @Mock
    private BuiltinAgentMaintenance builtinAgent;
    @InjectMocks
    private ManageScoringChecksService service;

    @Test
    void creatingACheckLocksTheCriterionBeforeTheCompetitionAndRechecksTheManualFlag() {
        when(rules.competitionForRoutingChange(3)).thenReturn(ScoringCompetition.builder().id(3).build());
        when(rules.linkedCriterion(3, 5)).thenReturn(ScoringCriterion.builder().id(5).manual(true).build());

        assertThrows(ValidationException.class,
            () -> service.createCheck(3, CheckCommand.builder().criterionId(5).build()));

        var order = inOrder(scoreLocks, rules);
        order.verify(scoreLocks).lockCriterionForUpdate(5);
        order.verify(rules).competitionForRoutingChange(3);
        order.verify(rules).linkedCriterion(3, 5);
    }

    private void stubHostWrites() {
        when(rules.changeableCompetition(3)).thenReturn(ScoringCompetition.builder().id(3).name("Final").build());
        when(setup.findHosts(3)).thenReturn(List.of());
        when(setup.saveHost(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createHostTrimsTheName() {
        stubHostWrites();
        TargetHost saved = service.createHost(3, new HostCommand("  web1 ", "10.0.0.5", null));

        assertEquals("web1", saved.getName());
    }

    @Test
    void updateHostTrimsTheName() {
        stubHostWrites();
        when(setup.findHost(3, 8)).thenReturn(Optional.of(
            TargetHost.builder().id(8).competitionId(3).name("web1").address("10.0.0.5").build()));

        TargetHost saved = service.updateHost(3, 8, new HostCommand("web2\t", "10.0.0.6", null));

        assertEquals("web2", saved.getName());
    }
}
