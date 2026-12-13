package com.arbitaja.backend.competition.core.application.competitor;

import com.arbitaja.backend.competition.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.competition.core.domain.exception.StateConflictException;
import com.arbitaja.backend.competition.core.domain.model.CompetitorPersonalData;
import com.arbitaja.backend.competition.core.domain.model.School;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionMembershipPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort.UserIdentity;
import static org.junit.jupiter.api.Assertions.assertNull;
import com.arbitaja.backend.competition.core.domain.exception.DuplicateEntityException;
import com.arbitaja.backend.competition.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.model.Competitor;
import com.arbitaja.backend.competition.core.port.in.competitor.ManageCompetitorUseCase;
import com.arbitaja.backend.competition.core.port.out.competitor.CompetitorRepositoryPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ManageCompetitorServiceTest {

    @Mock
    private CompetitorRepositoryPort competitorRepository;

    @Mock
    private CompetitionMembershipPort competitionMembershipPort;

    @Mock
    private CompetitorUserLinkGatewayPort userLink;

    @Mock
    private CompetitionRepositoryPort competitionRepository;

    @InjectMocks
    private ManageCompetitorService service;

    @Mock
    private com.arbitaja.backend.competition.core.port.out.school.SchoolRepositoryPort schoolRepository;

    private static final UserIdentity JUDGE = new UserIdentity(50, "judge", "Judge Kask", "judge@example.com", 1);

    private static Competitor existing(String fullName, String email) {
        return Competitor.builder().id(9).alias("runner").publicDisplayNameType(1)
            .personalData(CompetitorPersonalData.builder().id(500).fullName(fullName).email(email)
                .school(School.builder().id(1).build()).build())
            .build();
    }

    private static Competitor linked() {
        Competitor competitor = existing("Judge Kask", "judge@example.com");
        competitor.setUserId(50);
        competitor.setUsername("judge");
        return competitor;
    }

    @Test
    void aUsersEmailNeedsNoLink() {
        when(competitorRepository.existsByAlias("runner")).thenReturn(false);
        when(competitorRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.createCompetitor(ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias("runner").publicDisplayNameType(1).fullName("Runner").email("judge@example.com").schoolId(1).build());

        verify(userLink, never()).recordLink(any(), any(), any());
    }

    @Test
    void creatingLinkedCopiesTheUsersDataAndIsAudited() {
        when(competitorRepository.existsByAlias("runner")).thenReturn(false);
        when(userLink.findUser(50)).thenReturn(Optional.of(JUDGE));
        when(userLink.refusalToLink(JUDGE)).thenReturn(Optional.empty());
        when(competitorRepository.save(any())).thenAnswer(inv -> {
            Competitor c = inv.getArgument(0);
            c.setId(9);
            return c;
        });

        Competitor saved = service.createCompetitor(ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias("runner").publicDisplayNameType(1).userId(50).build());

        assertEquals(50, saved.getUserId());
        assertEquals("Judge Kask", saved.getPersonalData().getFullName());
        assertNull(saved.getPersonalData().getId());
        verify(userLink).recordLink(JUDGE, 9, "runner");
    }

    @Test
    void linkingWithoutTheRightIs403() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(existing("Mari", "mari@example.com")));
        when(userLink.findUser(50)).thenReturn(Optional.of(JUDGE));
        when(userLink.refusalToLink(JUDGE)).thenReturn(Optional.of("You can't link"));

        assertThrows(ForbiddenException.class, () -> service.linkToUser(9, 50));
        verify(competitorRepository, never()).setLinkedUser(anyInt(), any());
    }

    @Test
    void linkingWithDifferingDataKeepsItInPublishedCompetitions() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(existing("Mari Tamm", "mari@kool.ee")));
        when(userLink.findUser(50)).thenReturn(Optional.of(JUDGE));
        when(userLink.refusalToLink(JUDGE)).thenReturn(Optional.empty());

        service.linkToUser(9, 50);

        verify(competitorRepository).keepOwnDataInPublishedCompetitions(9);
        verify(competitorRepository).setLinkedUser(9, 50);
        verify(userLink).recordLink(JUDGE, 9, "runner");
    }

    @Test
    void linkingTheSamePersonKeepsNothing() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(existing(" Judge Kask ", "JUDGE@example.com")));
        when(userLink.findUser(50)).thenReturn(Optional.of(JUDGE));
        when(userLink.refusalToLink(JUDGE)).thenReturn(Optional.empty());

        service.linkToUser(9, 50);

        verify(competitorRepository, never()).keepOwnDataInPublishedCompetitions(anyInt());
        verify(competitorRepository).setLinkedUser(9, 50);
    }

    @Test
    void linkingToAnotherUserNeedsAnUnlinkFirst() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(linked()));

        assertThrows(StateConflictException.class, () -> service.linkToUser(9, 51));
    }

    @Test
    void unlinkingClearsKeptDataAndIsAudited() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(linked()));
        when(userLink.findUser(50)).thenReturn(Optional.of(JUDGE));
        when(userLink.refusalToLink(JUDGE)).thenReturn(Optional.empty());

        service.unlinkFromUser(9);

        verify(competitorRepository).clearKeptData(9);
        verify(competitorRepository).setLinkedUser(9, null);
        verify(userLink).recordUnlink(JUDGE, 9, "runner");
    }

    @Test
    void aLinkedCompetitorsNameCanNotChangeButItsAliasCan() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(linked()));
        when(competitorRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var ex = assertThrows(StateConflictException.class, () -> service.updateCompetitor(9,
            ManageCompetitorUseCase.UpsertCompetitorCommand.builder().alias("runner").publicDisplayNameType(1)
                .fullName("Other Name").build()));
        assertEquals("Competitor 'runner' is linked to user 'judge'. Change the user's profile instead.", ex.getMessage());

        Competitor saved = service.updateCompetitor(9, ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias("renamed").publicDisplayNameType(3).fullName("Judge Kask").email("judge@example.com").schoolId(1).build());
        assertEquals("renamed", saved.getAlias());
        assertNull(saved.getPersonalData().getFullName());
        assertEquals(50, saved.getUserId());
    }

    @Test
    void anUnlinkedCompetitorsNameIsEditedDirectly() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(existing("Mari", "mari@example.com")));
        when(competitorRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Competitor saved = service.updateCompetitor(9, ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias("runner").publicDisplayNameType(1).fullName("Mari Tamm").email("mari@example.com").build());

        assertEquals("Mari Tamm", saved.getPersonalData().getFullName());
        assertNull(saved.getPersonalData().getEmail());
        verify(userLink, never()).refusalToLink(any());
    }

    @Test
    void thePreviewNamesTheDifferencesAndTheCompetitionsThatKeepData() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(existing("Mari Tamm", "judge@example.com")));
        when(userLink.findUser(50)).thenReturn(Optional.of(JUDGE));
        when(userLink.refusalToLink(JUDGE)).thenReturn(Optional.empty());
        when(competitorRepository.publishedCompetitionsWithoutKeptData(9)).thenReturn(java.util.List.of("Noor meister 2026"));

        var preview = service.previewLink(9, 50);

        assertEquals(java.util.List.of("full_name"), preview.differingFields());
        assertEquals(java.util.List.of("Noor meister 2026"), preview.keptInCompetitions());
    }

    @Test
    void createCompetitorCreatesNewCompetitor() {
        ManageCompetitorUseCase.UpsertCompetitorCommand command = ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias("runner-1")
            .publicDisplayNameType(1)
            .fullName("Runner One")
            .email("runner1@example.com")
            .build();

        Competitor saved = Competitor.builder().id(4).alias("runner-1").publicDisplayNameType(1).build();

        when(competitorRepository.existsByAlias("runner-1")).thenReturn(false);
        when(competitorRepository.save(any(Competitor.class))).thenReturn(saved);

        Competitor result = service.createCompetitor(command);

        assertEquals(4, result.getId());
        assertEquals("runner-1", result.getAlias());
    }

    @Test
    void createCompetitorThrowsOnDuplicateAlias() {
        ManageCompetitorUseCase.UpsertCompetitorCommand command = ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias("runner-dup")
            .publicDisplayNameType(1)
            .build();

        when(competitorRepository.existsByAlias("runner-dup")).thenReturn(true);

        assertThrows(DuplicateEntityException.class, () -> service.createCompetitor(command));
    }

    @Test
    void updateCompetitorThrowsWhenCompetitorMissing() {
        ManageCompetitorUseCase.UpsertCompetitorCommand command = ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias("runner-updated")
            .publicDisplayNameType(2)
            .build();

        when(competitorRepository.findById(10)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.updateCompetitor(10, command));
    }

    @Test
    void deleteCompetitorDeletesCompetitorWithoutScores() {
        when(competitorRepository.findById(7)).thenReturn(Optional.of(Competitor.builder().id(7).alias("runner-7").build()));
        when(competitorRepository.hasScoringHistory(7)).thenReturn(false);

        service.deleteCompetitor(7);

        verify(competitorRepository).deleteById(7);
    }

    @Test
    void deleteCompetitorThrowsWhenCompetitorMissing() {
        when(competitorRepository.findById(8)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.deleteCompetitor(8));
        verify(competitorRepository, never()).deleteById(anyInt());
    }

    @Test
    void deleteCompetitorThrowsWhenCompetitorHasScores() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(Competitor.builder().id(9).alias("runner-9").build()));
        when(competitorRepository.hasScoringHistory(9)).thenReturn(true);

        assertThrows(EntityInUseException.class, () -> service.deleteCompetitor(9));
        verify(competitorRepository, never()).deleteById(anyInt());
    }
}
