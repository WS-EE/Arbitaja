package com.arbitaja.backend.scoring.core.application.criterion;

import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.port.in.criterion.ManageScoringCriterionUseCase;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.CompetitionScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.ScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.scoring.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageScoringCriterionServiceTest {

    @Mock
    private ScoringCriterionRepositoryPort scoringCriterionRepository;

    @Mock
    private CompetitionScoringCriterionRepositoryPort competitionCriterionRepository;

    @Mock
    private ScoringCompetitionLookupPort competitionLookup;

    @Spy
    private DeletedDataRetention retention = new DeletedDataRetention(90);

    @Mock
    private ScoreLockPort scoreLocks;

    @InjectMocks
    private ManageScoringCriterionService service;

    @Test
    void createScoringCriterionPersistsAndReturnsCriterion() {
        ManageScoringCriterionUseCase.UpsertScoringCriterionCommand command =
            ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder()
                .name("speed")
                .totalPoints(10.0)
                .build();
        ScoringCriterion saved = ScoringCriterion.builder().id(11).name("speed").totalPoints(10.0).build();

        when(scoringCriterionRepository.save(any(ScoringCriterion.class))).thenReturn(saved);

        ScoringCriterion result = service.createScoringCriterion(command);

        assertEquals(11, result.getId());
        assertEquals("speed", result.getName());
        verify(competitionCriterionRepository, never()).linkCriterionToCompetition(any(), any());
    }

    @Test
    void createScoringCriterionLinksToCompetitionWhenIdProvided() {
        ManageScoringCriterionUseCase.UpsertScoringCriterionCommand command =
            ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder()
                .name("speed")
                .totalPoints(10.0)
                .competitionId(5)
                .build();
        ScoringCriterion saved = ScoringCriterion.builder().id(11).name("speed").totalPoints(10.0).build();

        when(competitionLookup.findForRoutingChange(5)).thenReturn(Optional.of(ScoringCompetition.builder().id(5).build()));
        when(scoringCriterionRepository.save(any(ScoringCriterion.class))).thenReturn(saved);

        service.createScoringCriterion(command);

        var order = inOrder(competitionLookup, scoringCriterionRepository, competitionCriterionRepository);
        order.verify(competitionLookup).findForRoutingChange(5);
        order.verify(scoringCriterionRepository).save(any(ScoringCriterion.class));
        order.verify(competitionCriterionRepository).linkCriterionToCompetition(5, 11);
    }

    @Test
    void createScoringCriterionThrowsWhenCompetitionMissing() {
        ManageScoringCriterionUseCase.UpsertScoringCriterionCommand command =
            ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder()
                .name("speed")
                .totalPoints(10.0)
                .competitionId(404)
                .build();
        when(competitionLookup.findForRoutingChange(404)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.createScoringCriterion(command));
        verify(scoringCriterionRepository, never()).save(any());
    }


    @Test
    void updateScoringCriterionUpdatesFields() {
        ScoringCriterion existing = ScoringCriterion.builder().id(7).name("old").totalPoints(10.0).build();
        ManageScoringCriterionUseCase.UpsertScoringCriterionCommand command =
            ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder()
                .name("renamed")
                .description("updated")
                .totalPoints(20.0)
                .build();

        when(scoringCriterionRepository.findById(7)).thenReturn(Optional.of(existing));
        ArgumentCaptor<ScoringCriterion> savedCaptor = ArgumentCaptor.forClass(ScoringCriterion.class);
        when(scoringCriterionRepository.save(savedCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));

        ScoringCriterion result = service.updateScoringCriterion(7, command);

        assertEquals("renamed", result.getName());
        assertEquals("updated", result.getDescription());
        assertEquals(20.0, result.getTotalPoints());
        assertEquals("renamed", savedCaptor.getValue().getName());
    }

    @Test
    void loweringTotalBelowARecordedScoreIsRefused() {
        ScoringCriterion existing = ScoringCriterion.builder().id(7).name("Wiring").totalPoints(10.0).build();
        ManageScoringCriterionUseCase.UpsertScoringCriterionCommand command =
            ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder().name("Wiring").totalPoints(5.0).build();
        when(scoringCriterionRepository.findById(7)).thenReturn(Optional.of(existing));
        when(scoringCriterionRepository.findHighestRecoverableScore(7))
            .thenReturn(Optional.of(new ScoringCriterionRepositoryPort.RecordedScore(8.0, "Final")));

        var ex = assertThrows(com.arbitaja.backend.scoring.core.domain.exception.EntityInUseException.class,
            () -> service.updateScoringCriterion(7, command));

        assertEquals("Scoring criterion 'Wiring' can't have total points 5.0: a competitor in 'Final' already has 8.0 for it",
            ex.getMessage());
        verify(scoringCriterionRepository, never()).save(any());
    }

    @Test
    void totalAtOrAboveTheHighestRecordedScoreIsAccepted() {
        ScoringCriterion existing = ScoringCriterion.builder().id(7).name("Wiring").totalPoints(10.0).build();
        ManageScoringCriterionUseCase.UpsertScoringCriterionCommand command =
            ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder().name("Wiring").totalPoints(8.0).build();
        when(scoringCriterionRepository.findById(7)).thenReturn(Optional.of(existing));
        when(scoringCriterionRepository.findHighestRecoverableScore(7))
            .thenReturn(Optional.of(new ScoringCriterionRepositoryPort.RecordedScore(8.0, "Final")));
        when(scoringCriterionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertEquals(8.0, service.updateScoringCriterion(7, command).getTotalPoints());
        var order = org.mockito.Mockito.inOrder(scoreLocks, scoringCriterionRepository);
        order.verify(scoreLocks).lockCriterionForUpdate(7);
        order.verify(scoringCriterionRepository).findHighestRecoverableScore(7);
        order.verify(scoringCriterionRepository).save(any());
    }

    @Test
    void updateScoringCriterionThrowsWhenMissing() {
        ManageScoringCriterionUseCase.UpsertScoringCriterionCommand command =
            ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder()
                .name("x")
                .totalPoints(1.0)
                .build();
        when(scoringCriterionRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.updateScoringCriterion(404, command));
    }

    @Test
    void deleteScoringCriterionThrowsWhenMissing() {
        when(scoringCriterionRepository.findById(404)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.deleteScoringCriterion(404));
        verify(scoringCriterionRepository, never()).deleteById(any());
    }

    @Test
    void deleteScoringCriterionDelegatesToRepositoryWhenFound() {
        ScoringCriterion existing = ScoringCriterion.builder().id(7).build();
        when(scoringCriterionRepository.findById(7)).thenReturn(Optional.of(existing));

        service.deleteScoringCriterion(7);

        verify(scoringCriterionRepository).deleteById(7);
    }

    @Test
    void addScoringCriterionToCompetitionLinksWhenBothExist() {
        when(competitionLookup.findForRoutingChange(1)).thenReturn(Optional.of(ScoringCompetition.builder().id(1).name("Final").build()));
        when(scoringCriterionRepository.findById(2)).thenReturn(Optional.of(ScoringCriterion.builder().id(2).build()));

        service.addScoringCriterionToCompetition(1, 2);

        verify(competitionCriterionRepository).linkCriterionToCompetition(1, 2);
    }

    @Test
    void addScoringCriterionToCompetitionThrowsWhenCompetitionMissing() {
        when(competitionLookup.findForRoutingChange(1)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.addScoringCriterionToCompetition(1, 2));
    }

    @Test
    void addScoringCriterionToCompetitionThrowsWhenCriterionMissing() {
        when(competitionLookup.findForRoutingChange(1)).thenReturn(Optional.of(ScoringCompetition.builder().id(1).name("Final").build()));
        when(scoringCriterionRepository.findById(2)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.addScoringCriterionToCompetition(1, 2));
    }

    @Test
    void deleteScoringCriterionRefusesWhenAScoringCheckTestsIt() {
        when(scoringCriterionRepository.findById(7)).thenReturn(Optional.of(ScoringCriterion.builder().id(7).name("Routing").build()));
        when(scoringCriterionRepository.countChecks(7)).thenReturn(2L);

        var ex = assertThrows(com.arbitaja.backend.scoring.core.domain.exception.EntityInUseException.class,
            () -> service.deleteScoringCriterion(7));

        assertEquals("Scoring criterion 'Routing' is tested by 2 scoring check(s). Delete them in the competitions' check setup first.",
            ex.getMessage());
        verify(scoringCriterionRepository, never()).deleteById(any());
    }

    @Test
    void aCriterionTestedByACheckCanNotBecomeManual() {
        when(scoringCriterionRepository.findById(7)).thenReturn(Optional.of(
            ScoringCriterion.builder().id(7).name("Routing").manual(false).build()));
        when(scoringCriterionRepository.countChecks(7)).thenReturn(1L);

        var ex = assertThrows(com.arbitaja.backend.scoring.core.domain.exception.EntityInUseException.class,
            () -> service.updateScoringCriterion(7, ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder()
                .name("Routing").totalPoints(5.0).manual(true).build()));

        assertEquals("Scoring criterion 'Routing' is tested by a scoring check, so it can't be manual. Delete the check first.",
            ex.getMessage());
        verify(scoringCriterionRepository, never()).save(any());
    }

    @Test
    void aCriterionWithoutChecksBecomesManual() {
        ScoringCriterion existing = ScoringCriterion.builder().id(7).name("Routing").manual(false).build();
        when(scoringCriterionRepository.findById(7)).thenReturn(Optional.of(existing));
        when(scoringCriterionRepository.countChecks(7)).thenReturn(0L);
        when(scoringCriterionRepository.save(any(ScoringCriterion.class))).thenAnswer(call -> call.getArgument(0));

        assertEquals(Boolean.TRUE, service.updateScoringCriterion(7, ManageScoringCriterionUseCase.UpsertScoringCriterionCommand
            .builder().name("Routing").totalPoints(5.0).manual(true).build()).getManual());
    }

    @Test
    void deleteScoringCriterionRefusesWhenScoresRecorded() {
        when(scoringCriterionRepository.findById(7)).thenReturn(Optional.of(ScoringCriterion.builder().id(7).name("Routing").build()));
        when(scoringCriterionRepository.hasScoringHistory(7)).thenReturn(true);

        var ex = assertThrows(com.arbitaja.backend.scoring.core.domain.exception.EntityInUseException.class,
            () -> service.deleteScoringCriterion(7));

        assertEquals(org.springframework.http.HttpStatus.CONFLICT, ex.getStatus());
        assertEquals(true, ex.getMessage().contains("Routing"));
        verify(scoringCriterionRepository, never()).deleteById(any());
    }

    @Test
    void anArchivedCompetitionsCriteriaLinksDoNotChange() {
        when(competitionLookup.findForRoutingChange(1)).thenReturn(Optional.of(
            ScoringCompetition.builder().id(1).name("Final").archivedAt(java.time.Instant.now()).build()));

        assertThrows(StateConflictException.class, () -> service.addScoringCriterionToCompetition(1, 2));
        assertThrows(StateConflictException.class, () -> service.removeScoringCriterionFromCompetition(1, 2));
        verify(competitionCriterionRepository, never()).linkCriterionToCompetition(any(), any());
        verify(competitionCriterionRepository, never()).unlinkCriterionFromCompetition(any(), any());
    }

    @Test
    void aCriterionOfAnArchivedOrDeletedCompetitionKeepsItsTotalAndStays() {
        ScoringCriterion criterion = ScoringCriterion.builder().id(7).name("Routing").totalPoints(10.0).build();
        when(scoringCriterionRepository.findById(7)).thenReturn(Optional.of(criterion));
        when(scoringCriterionRepository.findArchivedOrDeletedCompetitionsLinking(7)).thenReturn(java.util.List.of(
            new ScoringCriterionRepositoryPort.FrozenCompetition("Old Cup", null)));

        assertThrows(StateConflictException.class, () -> service.updateScoringCriterion(7,
            ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder().name("Routing").totalPoints(5.0).build()));
        assertThrows(StateConflictException.class, () -> service.deleteScoringCriterion(7));

        when(scoringCriterionRepository.findArchivedOrDeletedCompetitionsLinking(7)).thenReturn(java.util.List.of(
            new ScoringCriterionRepositoryPort.FrozenCompetition("Gone Cup", java.time.Instant.parse("2026-12-01T10:00:00Z"))));
        var ex = assertThrows(EntityInUseException.class, () -> service.deleteScoringCriterion(7));
        assertEquals(true, ex.getMessage().contains("'Gone Cup'") && ex.getMessage().contains("2027-03-01"), ex.getMessage());
        verify(scoringCriterionRepository, never()).deleteById(any());
        verify(scoringCriterionRepository, never()).save(any());
    }
}
