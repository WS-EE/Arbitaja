package com.arbitaja.backend.competition.core.application.competition;

import com.arbitaja.backend.competition.core.port.out.scoring.BuiltinAgentGatewayPort;
import com.arbitaja.backend.competition.core.domain.enums.CompetitionAuditAction;
import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import com.arbitaja.backend.competition.core.domain.exception.DuplicateEntityException;
import com.arbitaja.backend.competition.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.competition.core.domain.exception.StateConflictException;
import com.arbitaja.backend.competition.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.competition.core.port.out.audit.CompetitionAuditPort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitionPermissionGatewayPort;
import org.junit.jupiter.api.BeforeEach;
import com.arbitaja.backend.competition.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.exception.ValidationException;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.CompetitionCompetitor;
import com.arbitaja.backend.competition.core.domain.model.CompetitionOrganizer;
import com.arbitaja.backend.competition.core.port.in.competition.ManageCompetitionUseCase;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionCompetitorQueryPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionMembershipPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionOrganizerLookupPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.purge.AccessDataPurgePort;
import com.arbitaja.backend.competition.core.port.out.purge.ScoringDataPurgePort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageCompetitionServiceTest {

    @Mock
    private CompetitionRepositoryPort competitionRepository;

    @Mock
    private CompetitionOrganizerLookupPort organizerLookup;

    @Mock
    private CompetitionMembershipPort competitionMembership;

    @Mock
    private CompetitionCompetitorQueryPort competitionCompetitorQuery;

    @Mock
    private CompetitionPermissionGatewayPort permissionGateway;

    @Mock
    private CompetitionAuditPort audit;

    @Mock
    private ScoringDataPurgePort scoringPurge;

    @Mock
    private AccessDataPurgePort accessPurge;

    private final Instant now = Instant.parse("2026-12-12T12:00:00Z");

    @Mock
    private BuiltinAgentGatewayPort builtinAgent;

    private ManageCompetitionService service;

    @BeforeEach
    void setUp() {
        service = new ManageCompetitionService(competitionRepository, organizerLookup, competitionMembership,
            competitionCompetitorQuery, permissionGateway, audit, scoringPurge, accessPurge, new DeletedDataRetention(90),
            builtinAgent, Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void createCompetitionCreatesEntityWhenValid() {
        ManageCompetitionUseCase.UpsertCompetitionCommand command = ManageCompetitionUseCase.UpsertCompetitionCommand.builder()
            .name("Noor Meister")
            .startTime(Timestamp.valueOf("2026-04-06 09:00:00"))
            .endTime(Timestamp.valueOf("2026-04-06 18:00:00"))
            .organizerId(7)
            .publishScores(true)
            .build();

        CompetitionOrganizer organizer = CompetitionOrganizer.builder().id(7).username("admin").build();
        Competition saved = Competition.builder().id(11).name("Noor Meister").organizer(organizer).build();

        when(competitionRepository.existsByName("Noor Meister")).thenReturn(false);
        when(organizerLookup.findById(7)).thenReturn(Optional.of(organizer));
        when(competitionRepository.save(any(Competition.class))).thenReturn(saved);

        Competition result = service.createCompetition(command);

        assertEquals(11, result.getId());
        assertEquals("Noor Meister", result.getName());
        assertEquals(7, result.getOrganizer().getId());
    }

    @Test
    void createAndUpdateRefuseAShowTimeAfterTheEndAndSaveNothing() {
        ManageCompetitionUseCase.UpsertCompetitionCommand command = ManageCompetitionUseCase.UpsertCompetitionCommand.builder()
            .name("Late show")
            .startTime(Timestamp.valueOf("2026-04-06 09:00:00"))
            .endTime(Timestamp.valueOf("2026-04-06 18:00:00"))
            .scoreShowtime(Timestamp.valueOf("2026-04-06 20:00:00"))
            .organizerId(7)
            .build();
        CompetitionOrganizer organizer = CompetitionOrganizer.builder().id(7).username("admin").build();
        when(organizerLookup.findById(7)).thenReturn(Optional.of(organizer));
        when(competitionRepository.existsByName("Late show")).thenReturn(false);
        when(competitionRepository.findForUpdate(3)).thenReturn(Optional.of(Competition.builder().id(3).build()));
        when(competitionRepository.existsByNameAndIdNot("Late show", 3)).thenReturn(false);

        assertThrows(ValidationException.class, () -> service.createCompetition(command));
        assertThrows(ValidationException.class, () -> service.updateCompetition(3, command));

        verify(competitionRepository, never()).save(any(Competition.class));
    }

    @Test
    void createCompetitionThrowsOnDuplicateName() {
        ManageCompetitionUseCase.UpsertCompetitionCommand command = ManageCompetitionUseCase.UpsertCompetitionCommand.builder()
            .name("Taken")
            .startTime(Timestamp.valueOf("2026-04-06 09:00:00"))
            .endTime(Timestamp.valueOf("2026-04-06 18:00:00"))
            .organizerId(7)
            .build();

        when(competitionRepository.existsByName("Taken")).thenReturn(true);

        assertThrows(DuplicateEntityException.class, () -> service.createCompetition(command));
    }

    @Test
    void updateCompetitionThrowsWhenCompetitionMissing() {
        ManageCompetitionUseCase.UpsertCompetitionCommand command = ManageCompetitionUseCase.UpsertCompetitionCommand.builder()
            .name("Updated")
            .startTime(Timestamp.valueOf("2026-04-06 09:00:00"))
            .endTime(Timestamp.valueOf("2026-04-06 18:00:00"))
            .build();

        when(competitionRepository.findForUpdate(404)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.updateCompetition(404, command));
    }

    @Test
    void addCompetitorToCompetitionAddsLinkAndReturnsEnrichedCompetition() {
        Competition competition = Competition.builder().id(9).name("Spring Cup").build();
        Set<CompetitionCompetitor> competitors = Set.of(
            CompetitionCompetitor.builder().id(3).fullName("Bob").alias("B").build()
        );

        when(competitionRepository.findForUpdate(9)).thenReturn(Optional.of(competition));
        when(competitionRepository.findById(9)).thenReturn(Optional.of(competition));
        when(competitionMembership.existsCompetitor(3)).thenReturn(true);
        when(competitionMembership.isCompetitorInCompetition(9, 3)).thenReturn(false);
        when(competitionCompetitorQuery.findByCompetitionId(9)).thenReturn(competitors);

        Competition result = service.addCompetitorToCompetition(9, 3);

        assertEquals(1, result.getCompetitors().size());
        verify(competitionMembership).addCompetitorToCompetition(9, 3);
    }

    @Test
    void addCompetitorToCompetitionThrowsWhenCompetitorAlreadyAssigned() {
        Competition competition = Competition.builder().id(9).name("Spring Cup").build();
        when(competitionRepository.findForUpdate(9)).thenReturn(Optional.of(competition));
        when(competitionMembership.existsCompetitor(3)).thenReturn(true);
        when(competitionMembership.isCompetitorInCompetition(9, 3)).thenReturn(true);

        assertThrows(DuplicateEntityException.class, () -> service.addCompetitorToCompetition(9, 3));
    }

    @Test
    void removeCompetitorFromCompetitionThrowsWhenLinkMissing() {
        Competition competition = Competition.builder().id(9).name("Spring Cup").build();
        when(competitionRepository.findForUpdate(9)).thenReturn(Optional.of(competition));
        when(competitionMembership.existsCompetitor(3)).thenReturn(true);
        when(competitionMembership.isCompetitorInCompetition(9, 3)).thenReturn(false);

        assertThrows(EntityNotFoundException.class, () -> service.removeCompetitorFromCompetition(9, 3));
    }

    @Test
    void overwriteCompetitionCompetitorsReplacesMembershipUsingSetDifference() {
        Competition competition = Competition.builder().id(9).name("Spring Cup").build();
        Set<CompetitionCompetitor> currentCompetitors = Set.of(
            CompetitionCompetitor.builder().id(1).alias("A").build(),
            CompetitionCompetitor.builder().id(2).alias("B").build()
        );
        Set<CompetitionCompetitor> updatedCompetitors = Set.of(
            CompetitionCompetitor.builder().id(2).alias("B").build(),
            CompetitionCompetitor.builder().id(3).alias("C").build()
        );

        when(competitionRepository.findForUpdate(9)).thenReturn(Optional.of(competition));
        when(competitionRepository.findById(9)).thenReturn(Optional.of(competition));
        when(competitionCompetitorQuery.findByCompetitionId(9)).thenReturn(currentCompetitors, updatedCompetitors);
        when(competitionMembership.existsCompetitor(2)).thenReturn(true);
        when(competitionMembership.existsCompetitor(3)).thenReturn(true);

        Competition result = service.overwriteCompetitionCompetitors(9, java.util.List.of(2, 3));

        verify(competitionMembership).removeCompetitorFromCompetition(9, 1);
        verify(competitionMembership).addCompetitorToCompetition(9, 3);
        assertEquals(2, result.getCompetitors().size());
    }

    @Test
    void overwriteCompetitionCompetitorsThrowsWhenRequestedCompetitorDoesNotExist() {
        Competition competition = Competition.builder().id(9).name("Spring Cup").build();
        when(competitionRepository.findForUpdate(9)).thenReturn(Optional.of(competition));
        when(competitionMembership.existsCompetitor(999)).thenReturn(false);

        assertThrows(EntityNotFoundException.class, () -> service.overwriteCompetitionCompetitors(9, java.util.List.of(999)));
        verify(competitionMembership, never()).addCompetitorToCompetition(anyInt(), anyInt());
        verify(competitionMembership, never()).removeCompetitorFromCompetition(anyInt(), anyInt());
    }

    @Test
    void deleteCompetitionDeletesWhenNoScoresRecorded() {
        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(Competition.builder().id(4).name("Empty Cup").build()));
        when(competitionRepository.countScores(4)).thenReturn(0L);
        when(scoringPurge.purgeCompetition(4))
            .thenReturn(new ScoringDataPurgePort.PurgedScoring(0, List.of(5), List.of(77)));

        service.deleteCompetition(4, null, "admin");

        // Spec 0041: the same removal as the purge, scoring (holds included) before PAM before the row.
        InOrder order = inOrder(scoringPurge, accessPurge, competitionRepository);
        order.verify(scoringPurge).purgeCompetition(4);
        order.verify(accessPurge).purgeCompetition(4, List.of(77));
        order.verify(competitionRepository).purge(4);
    }

    @Test
    void deleteCompetitionRefusesAScoreRecordedSinceTheCount() {
        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(Competition.builder().id(4).name("Empty Cup").build()));
        when(competitionRepository.countScores(4)).thenReturn(0L);
        when(scoringPurge.purgeCompetition(4))
            .thenReturn(new ScoringDataPurgePort.PurgedScoring(1, List.of(), List.of()));

        // the exception rolls back the scoring purge's delete
        assertThrows(StateConflictException.class, () -> service.deleteCompetition(4, null, "admin"));
        verifyNoInteractions(accessPurge);
        verify(competitionRepository, never()).purge(anyInt());
    }

    @Test
    void deleteCompetitionWithoutScoresRefusesRoleAssignmentsAndRemovesNothing() {
        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(Competition.builder().id(4).name("Empty Cup").build()));
        when(competitionRepository.countScores(4)).thenReturn(0L);
        when(competitionRepository.countRoleAssignments(4)).thenReturn(2L);

        assertThrows(EntityInUseException.class, () -> service.deleteCompetition(4, null, "admin"));
        verifyNoInteractions(scoringPurge, accessPurge);
        verify(competitionRepository, never()).purge(anyInt());
    }

    @Test
    void deleteCompetitionWithScoresRefusesUntilArchived() {
        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(Competition.builder().id(4).name("Scored Cup").build()));
        when(competitionRepository.countScores(4)).thenReturn(3L);

        var ex = assertThrows(StateConflictException.class, () -> service.deleteCompetition(4, null, "admin"));

        assertEquals("Competition 'Scored Cup' has recorded scores. Archive it first.", ex.getMessage());
        verify(competitionRepository, never()).purge(anyInt());
        verify(competitionRepository, never()).markDeleted(anyInt(), any(), any());
    }

    @Test
    void deleteArchivedCompetitionWithScoresNeedsTheDeleteScoresKey() {
        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(archived()));
        when(competitionRepository.countScores(4)).thenReturn(3L);

        assertThrows(ForbiddenException.class, () -> service.deleteCompetition(4, "Old Cup", "organiser"));
        verify(competitionRepository, never()).markDeleted(anyInt(), any(), any());
    }

    @Test
    void deleteArchivedCompetitionWithScoresMarksItDeletedAndAudits() {
        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(archived()));
        when(competitionRepository.countScores(4)).thenReturn(3L);
        when(permissionGateway.userHasPermissions(eq("admin"),
            eq(new CompetitionPermissionCode[]{CompetitionPermissionCode.DELETE_SCORING_RESULTS}), isNull())).thenReturn(true);
        when(organizerLookup.findByUsername("admin")).thenReturn(Optional.of(CompetitionOrganizer.builder().id(1).build()));

        service.deleteCompetition(4, "Old Cup", "admin");

        verify(competitionRepository).markDeleted(4, 1, now);
        verify(competitionRepository, never()).purge(anyInt());
        verify(audit).record(eq(CompetitionAuditAction.COMPETITION_DELETED), eq(4), argThat(details ->
            Long.valueOf(3).equals(details.get("score_count"))
                && "2027-03-12T12:00:00Z".equals(details.get("purge_date"))));
    }

    @Test
    void deleteCompetitionThrowsWhenMissing() {
        when(competitionRepository.findForUpdate(404)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.deleteCompetition(404, null, "admin"));
        verify(competitionRepository, never()).purge(anyInt());
    }

    @Test
    void archiveRefusesBeforeTheEndAndBeforePublishing() {
        Competition running = ended().endTime(Timestamp.from(now.plusSeconds(60))).build();
        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(running));
        assertEquals("The competition hasn't ended yet",
            assertThrows(StateConflictException.class, () -> service.archiveCompetition(4, "admin")).getMessage());

        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(ended().publishScores(false).build()));
        assertEquals("Publish the scores before archiving",
            assertThrows(StateConflictException.class, () -> service.archiveCompetition(4, "admin")).getMessage());
        verify(competitionRepository, never()).markArchived(anyInt(), any(), any());
    }

    @Test
    void archiveMarksAnEndedPublishedCompetitionAndAudits() {
        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(ended().build()));
        when(competitionRepository.findById(4)).thenReturn(Optional.of(archived()));
        when(organizerLookup.findByUsername("org")).thenReturn(Optional.of(CompetitionOrganizer.builder().id(5).build()));

        service.archiveCompetition(4, "org");

        verify(competitionRepository).markArchived(4, 5, now);
        verify(audit).record(eq(CompetitionAuditAction.COMPETITION_ARCHIVED), eq(4), any());
    }

    @Test
    void anArchivedCompetitionRefusesChanges() {
        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(archived()));

        assertThrows(StateConflictException.class, () -> service.addCompetitorToCompetition(4, 1));
        assertThrows(StateConflictException.class, () -> service.removeCompetitorFromCompetition(4, 1));
        assertThrows(StateConflictException.class, () -> service.overwriteCompetitionCompetitors(4, java.util.List.of()));
        var ex = assertThrows(StateConflictException.class, () -> service.updateCompetition(4,
            ManageCompetitionUseCase.UpsertCompetitionCommand.builder().name("Old Cup").organizerId(1).build()));
        assertEquals("Competition 'Old Cup' is archived. Unarchive it before changing it.", ex.getMessage());
        verify(competitionMembership, never()).addCompetitorToCompetition(anyInt(), anyInt());
        verify(competitionRepository, never()).save(any());
    }

    @Test
    void unarchiveAndRestoreFollowTheState() {
        when(competitionRepository.findForUpdate(4)).thenReturn(Optional.of(ended().build()));
        assertThrows(StateConflictException.class, () -> service.unarchiveCompetition(4));

        when(competitionRepository.findDeletedForUpdate(5)).thenReturn(Optional.empty());
        assertThrows(EntityNotFoundException.class, () -> service.restoreCompetition(5));
        verify(competitionRepository, never()).clearDeleted(anyInt());
    }

    @Test
    void aDeletedCompetitionKeepsItsName() {
        when(competitionRepository.existsByName("Old Cup")).thenReturn(false);
        when(competitionRepository.findDeletionOfName("Old Cup")).thenReturn(Optional.of(now));

        var ex = assertThrows(DuplicateEntityException.class, () -> service.createCompetition(
            ManageCompetitionUseCase.UpsertCompetitionCommand.builder().name("Old Cup").organizerId(1).build()));

        assertEquals("A deleted competition is called 'Old Cup'. Restore it or wait until 2027-03-12.", ex.getMessage());
    }

    private Competition.CompetitionBuilder ended() {
        return Competition.builder().id(4).name("Old Cup")
            .startTime(Timestamp.from(now.minusSeconds(7200)))
            .endTime(Timestamp.from(now.minusSeconds(3600)))
            .publishScores(true);
    }

    private Competition archived() {
        return ended().archivedAt(now.minusSeconds(60)).build();
    }
}
