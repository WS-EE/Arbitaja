package com.arbitaja.backend.competition.adapter.util;

import com.arbitaja.backend.competition.adapter.in.web.competition.dto.request.CompetitionUpsertRequest;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.response.CompetitionResponse;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.response.DeletedCompetitionResponse;
import com.arbitaja.backend.competition.adapter.in.web.competition.dto.response.ScoresOutsideTimesResponse;
import com.arbitaja.backend.competition.core.domain.model.DeletedCompetition;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.ScoresOutsideTimes;
import com.arbitaja.backend.competition.core.port.in.competition.ManageCompetitionUseCase;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Maps web DTOs to use-case commands and domain models to API responses.
 */
@Component
public class CompetitionWebMapper {

    public ManageCompetitionUseCase.UpsertCompetitionCommand toCommand(CompetitionUpsertRequest request) {
        return ManageCompetitionUseCase.UpsertCompetitionCommand.builder()
            .name(request.name())
            .startTime(request.startTime())
            .endTime(request.endTime())
            .scoreShowtime(request.scoreShowtime())
            .publishScores(request.publishScores())
            .organizerId(request.organizerId())
            .build();
    }

    /**
     * What the person asking may see of a competition's people (spec 0015). Competitions are
     * public, so the default is the least: display names and the organizer's full name.
     */
    public record Viewer(boolean seesCompetitorDetails, boolean seesOrganizerUsername) {
        public static final Viewer PUBLIC = new Viewer(false, false);
    }

    public CompetitionResponse toResponse(Competition competition, Viewer viewer) {
        return toResponse(competition, viewer, null);
    }

    /** With the counts of scores outside the competition's times, for the update response (spec 0027). */
    public CompetitionResponse toResponse(Competition competition, Viewer viewer, ScoresOutsideTimes outside) {
        CompetitionResponse.OrganizerResponse organizer = null;
        if (competition.getOrganizer() != null) {
            organizer = new CompetitionResponse.OrganizerResponse(
                competition.getOrganizer().getId(),
                competition.getOrganizer().getFullName(),
                viewer.seesOrganizerUsername() ? competition.getOrganizer().getUsername() : null
            );
        }

        Set<CompetitionResponse.CompetitorResponse> competitors = competition.getCompetitors().stream()
            .map(c -> new CompetitionResponse.CompetitorResponse(
                c.getId(),
                c.displayName(),
                viewer.seesCompetitorDetails() ? c.getFullName() : null,
                viewer.seesCompetitorDetails() ? c.getAlias() : null))
            .collect(Collectors.toSet());

        return new CompetitionResponse(
            competition.getId(),
            competition.getName(),
            competition.getStartTime(),
            competition.getEndTime(),
            competition.getScoreShowtime(),
            competition.getPublishScores(),
            organizer,
            competitors,
            competition.getArchivedAt(),
            viewer.seesOrganizerUsername() ? competition.getArchivedByUsername() : null,
            outside == null ? null : outside.beforeStart(),
            outside == null ? null : outside.afterEnd()
        );
    }

    public ScoresOutsideTimesResponse toResponse(ScoresOutsideTimes outside) {
        return new ScoresOutsideTimesResponse(outside.beforeStart(), outside.firstBeforeStart(), outside.afterEnd(),
            outside.lastAfterEnd());
    }

    public DeletedCompetitionResponse toDeletedResponse(DeletedCompetition deleted) {
        return new DeletedCompetitionResponse(deleted.id(), deleted.name(), deleted.deletedAt(),
            deleted.deletedByUsername(), deleted.scoreCount(), deleted.purgeDate());
    }
}

