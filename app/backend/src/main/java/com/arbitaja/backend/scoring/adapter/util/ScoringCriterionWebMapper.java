package com.arbitaja.backend.scoring.adapter.util;

import com.arbitaja.backend.scoring.adapter.in.web.criterion.dto.request.ScoringCriterionUpsertRequest;
import com.arbitaja.backend.scoring.adapter.in.web.criterion.dto.response.ScoringCriterionResponse;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.port.in.criterion.ManageScoringCriterionUseCase;
import org.springframework.stereotype.Component;

@Component
public class ScoringCriterionWebMapper {

    public ManageScoringCriterionUseCase.UpsertScoringCriterionCommand toCommand(ScoringCriterionUpsertRequest request) {
        return ManageScoringCriterionUseCase.UpsertScoringCriterionCommand.builder()
            .name(request.name())
            .description(request.description())
            .manual(request.manual())
            .totalPoints(request.totalPoints())
            .generalized(request.generalized())
            .expectedResult(request.expectedResult())
            .template(request.template())
            .visibilityLevel(request.visibilityLevel())
            .scoringHostId(request.scoringHostId())
            .criteriaTemplateId(request.criteriaTemplateId())
            .competitionId(request.competitionId())
            .build();
    }

    public ScoringCriterionResponse toResponse(ScoringCriterion criterion) {
        return new ScoringCriterionResponse(
            criterion.getId(),
            criterion.getName(),
            criterion.getDescription(),
            criterion.getManual(),
            criterion.getTotalPoints(),
            criterion.getGeneralized(),
            criterion.getExpectedResult(),
            criterion.getTemplate(),
            criterion.getVisibilityLevel(),
            criterion.getScoringHostId(),
            criterion.getCriteriaTemplateId()
        );
    }
}
