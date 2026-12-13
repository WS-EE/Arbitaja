package com.arbitaja.backend.competition.adapter.util;

import com.arbitaja.backend.competition.adapter.in.web.competitor.dto.request.CompetitorUpsertRequest;
import com.arbitaja.backend.competition.adapter.in.web.competitor.dto.response.CompetitorResponse;
import com.arbitaja.backend.competition.adapter.in.web.competitor.dto.response.CompetitorUserLinkPreviewResponse;
import com.arbitaja.backend.competition.adapter.in.web.competitor.dto.response.PossibleUserResponse;
import com.arbitaja.backend.competition.core.port.in.competitor.GetCompetitorUseCase;
import com.arbitaja.backend.competition.core.domain.model.Competitor;
import com.arbitaja.backend.competition.core.domain.model.CompetitorPersonalData;
import com.arbitaja.backend.competition.core.port.in.competitor.ManageCompetitorUseCase;
import org.springframework.stereotype.Component;

@Component
public class CompetitorWebMapper {

    public ManageCompetitorUseCase.UpsertCompetitorCommand toCommand(CompetitorUpsertRequest request) {
        return ManageCompetitorUseCase.UpsertCompetitorCommand.builder()
            .alias(request.alias())
            .publicDisplayNameType(request.publicDisplayNameType())
            .fullName(request.fullName())
            .email(request.email())
            .schoolId(request.schoolId())
            .competitionId(request.competitionId())
            .userId(request.userId())
            .build();
    }

    public CompetitorResponse toResponse(Competitor competitor) {
        CompetitorResponse.PersonalDataResponse personalData = null;
        if (competitor.getPersonalData() != null) {
            CompetitorPersonalData p = competitor.getPersonalData();
            personalData = new CompetitorResponse.PersonalDataResponse(
                p.getId(),
                p.getFullName(),
                p.getEmail(),
                p.getSchool() != null ?
                    new CompetitorResponse.PersonalDataResponse.School(p.getSchool().getId(), p.getSchool().getName())
                    : null
            );
        }

        return new CompetitorResponse(
            competitor.getId(),
            competitor.getAlias(),
            competitor.getPublicDisplayNameType(),
            personalData,
            competitor.isLinked() ? new CompetitorResponse.LinkedUser(competitor.getUserId(), competitor.getUsername()) : null
        );
    }

    public CompetitorUserLinkPreviewResponse toResponse(ManageCompetitorUseCase.LinkPreview preview) {
        return new CompetitorUserLinkPreviewResponse(preview.competitorId(), preview.alias(), toPerson(preview.competitor()),
            preview.userId(), preview.username(), toPerson(preview.user()), preview.differingFields(),
            preview.keptInCompetitions());
    }

    public PossibleUserResponse toResponse(GetCompetitorUseCase.PossibleUser user) {
        return new PossibleUserResponse(user.id(), user.username(), user.fullName(), user.email());
    }

    private static CompetitorUserLinkPreviewResponse.Person toPerson(ManageCompetitorUseCase.PersonData person) {
        return new CompetitorUserLinkPreviewResponse.Person(person.fullName(), person.email(), person.schoolId(),
            person.schoolName());
    }
}
