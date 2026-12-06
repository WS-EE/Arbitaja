package com.arbitaja.backend.competition.core.application.competitor;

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

    @InjectMocks
    private ManageCompetitorService service;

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
