package com.arbitaja.backend.competition.core.application.competitor;

import com.arbitaja.backend.competition.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.competition.core.domain.model.CompetitorPersonalData;
import com.arbitaja.backend.competition.core.domain.model.School;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionMembershipPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort.UserIdentity;
import org.mockito.ArgumentCaptor;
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

    private static final UserIdentity JUDGE = new UserIdentity(50, "judge", 500);

    private static ManageCompetitorUseCase.UpsertCompetitorCommand.UpsertCompetitorCommandBuilder newCompetitor() {
        return ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias("runner").publicDisplayNameType(1).fullName("Runner").email("judge@example.com").schoolId(1);
    }

    private static Competitor existing(Integer personalDataId, String fullName, String email) {
        return Competitor.builder().id(9).alias("runner").publicDisplayNameType(1)
            .personalData(CompetitorPersonalData.builder().id(personalDataId).fullName(fullName).email(email)
                .school(School.builder().id(1).build()).build())
            .build();
    }

    @Test
    void emailOfAUserWithoutLinkingIs409() {
        when(userLink.findUserByEmail("judge@example.com")).thenReturn(Optional.of(JUDGE));

        DuplicateEntityException ex = assertThrows(DuplicateEntityException.class,
            () -> service.createCompetitor(newCompetitor().build()));

        assertEquals("This email belongs to user 'judge'. Link the competitor to that user, or use another email.",
            ex.getMessage());
        verify(competitorRepository, never()).save(any());
    }

    @Test
    void linkingByEmailUsesTheUsersPersonalDataAndIsAudited() {
        when(userLink.findUserByEmail("judge@example.com")).thenReturn(Optional.of(JUDGE));
        when(userLink.refusalToLink(JUDGE)).thenReturn(Optional.empty());
        ArgumentCaptor<Competitor> saved = ArgumentCaptor.forClass(Competitor.class);
        when(competitorRepository.save(saved.capture())).thenReturn(Competitor.builder().id(4).alias("runner").build());

        service.createCompetitor(newCompetitor().linkToUser(true).build());

        assertEquals(500, saved.getValue().getPersonalData().getId());
        assertNull(saved.getValue().getPersonalData().getFullName());
        verify(userLink).recordLink(JUDGE, 4, "runner");
    }

    @Test
    void linkingWithoutTheRightIs403() {
        when(userLink.findUserByEmail("judge@example.com")).thenReturn(Optional.of(JUDGE));
        when(userLink.refusalToLink(JUDGE)).thenReturn(Optional.of("you need ASSIGN_ROLES"));

        ForbiddenException ex = assertThrows(ForbiddenException.class,
            () -> service.createCompetitor(newCompetitor().linkToUser(true).build()));

        assertEquals("you need ASSIGN_ROLES", ex.getMessage());
        verify(competitorRepository, never()).save(any());
        verify(userLink, never()).recordLink(any(), any(), any());
    }

    @Test
    void pickingAUsersPersonalDataIsALinkToo() {
        when(userLink.findUserByPersonalData(500)).thenReturn(Optional.of(JUDGE));
        when(userLink.refusalToLink(JUDGE)).thenReturn(Optional.of("no"));

        assertThrows(ForbiddenException.class,
            () -> service.createCompetitor(newCompetitor().personalDataId(500).build()));
    }

    @Test
    void linkingByEmailWhenNoUserHasItIs400() {
        when(userLink.findUserByEmail("judge@example.com")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
            () -> service.createCompetitor(newCompetitor().linkToUser(true).build()));
    }

    @Test
    void nameCanBeCorrectedOnAnUnlinkedCompetitor() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(existing(70, "Runer", "r@example.com")));
        when(userLink.findUserByPersonalData(70)).thenReturn(Optional.empty());
        ArgumentCaptor<Competitor> saved = ArgumentCaptor.forClass(Competitor.class);
        when(competitorRepository.save(saved.capture())).thenAnswer(inv -> inv.getArgument(0));

        service.updateCompetitor(9, ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias("runner").publicDisplayNameType(1).personalDataId(70).fullName("Runner").email("r@example.com").build());

        CompetitorPersonalData written = saved.getValue().getPersonalData();
        assertEquals(70, written.getId());
        assertEquals("Runner", written.getFullName());
        assertNull(written.getEmail()); // unchanged fields are not passed on
    }

    @Test
    void changingAUsersNameThroughTheCompetitorNeedsTheRightToChangeTheUser() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(existing(500, "Judge", "judge@example.com")));
        when(userLink.findUserByPersonalData(500)).thenReturn(Optional.of(JUDGE));
        when(userLink.refusalToEditPersonalData(JUDGE)).thenReturn(Optional.of("you need MANAGE_USERS"));

        assertThrows(ForbiddenException.class, () -> service.updateCompetitor(9,
            ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
                .alias("runner").publicDisplayNameType(1).personalDataId(500).fullName("Renamed").build()));
        verify(competitorRepository, never()).save(any());
    }

    @Test
    void changingTheEmailToAnotherUsersIs409() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(existing(70, "Runner", "r@example.com")));
        when(userLink.findUserByPersonalData(70)).thenReturn(Optional.empty());
        when(userLink.findUserByEmail("judge@example.com")).thenReturn(Optional.of(JUDGE));

        assertThrows(DuplicateEntityException.class, () -> service.updateCompetitor(9,
            ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
                .alias("runner").publicDisplayNameType(1).email("judge@example.com").build()));
    }

    @Test
    void aliasOnlyEditDoesNotAskAboutUsers() {
        when(competitorRepository.findById(9)).thenReturn(Optional.of(existing(500, "Judge", "judge@example.com")));
        when(competitorRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.updateCompetitor(9, ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias("renamed").publicDisplayNameType(3).personalDataId(500).fullName("").email("").build());

        verify(userLink, never()).refusalToEditPersonalData(any());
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
