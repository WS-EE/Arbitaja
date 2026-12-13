package com.arbitaja.backend.scoring.adapter.out.persistence.mapper;

import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringCompetitionJpaEntity;
import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringCompetitorJpaEntity;
import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringCriterionJpaEntity;
import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringHistoryJpaEntity;
import com.arbitaja.backend.scoring.adapter.out.persistence.projection.ScoringCompetitorProjection;
import com.arbitaja.backend.scoring.adapter.out.persistence.projection.ScoringDashboardRowProjection;
import com.arbitaja.backend.scoring.adapter.out.persistence.projection.ScoringHistoryWithCriterionProjection;
import com.arbitaja.backend.scoring.core.domain.model.DashboardResultRow;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetitor;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import org.springframework.stereotype.Component;

/**
 * Maps between scoring persistence entities and scoring domain models.
 */
@Component
public class ScoringPersistenceMapper {

    public ScoringCriterion toDomain(ScoringCriterionJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        return ScoringCriterion.builder()
            .id(entity.getId())
            .name(entity.getName())
            .description(entity.getDescription())
            .manual(entity.getManual())
            .totalPoints(entity.getTotalPoints())
            .expectedResult(entity.getExpectedResult())
            .visibilityLevel(entity.getVisibilityLevel())
            .build();
    }

    public ScoringCriterionJpaEntity toEntity(ScoringCriterion domain) {
        if (domain == null) {
            return null;
        }
        return ScoringCriterionJpaEntity.builder()
            .id(domain.getId())
            .name(domain.getName())
            .description(domain.getDescription())
            .manual(domain.getManual())
            .totalPoints(domain.getTotalPoints())
            .expectedResult(domain.getExpectedResult())
            .visibilityLevel(domain.getVisibilityLevel())
            .build();
    }

    public ScoringCompetition toDomain(ScoringCompetitionJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        return ScoringCompetition.builder()
            .id(entity.getId())
            .name(entity.getName())
            .startTime(entity.getStartTime())
            .endTime(entity.getEndTime())
            .scoreShowtime(entity.getScoreShowtime())
            .publishScores(entity.getPublishScores())
            .archivedAt(entity.getArchivedAt())
            .agentScoringClosedAt(entity.getAgentScoringClosedAt())
            .build();
    }

    public ScoringCompetitor toDomain(ScoringCompetitorJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        String fullName = entity.getPersonalData() != null ? entity.getPersonalData().getFullName() : null;
        String schoolName = (entity.getPersonalData() != null && entity.getPersonalData().getSchool() != null)
            ? entity.getPersonalData().getSchool().getName()
            : null;
        return ScoringCompetitor.builder()
            .id(entity.getId())
            .alias(entity.getAlias())
            .publicDisplayNameType(entity.getPublicDisplayNameType())
            .fullName(fullName)
            .schoolName(schoolName)
            .build();
    }

    public ScoringCompetitor toDomain(ScoringCompetitorProjection projection) {
        if (projection == null) {
            return null;
        }
        return ScoringCompetitor.builder()
            .id(projection.getId())
            .alias(projection.getAlias())
            .publicDisplayNameType(projection.getPublicDisplayNameType())
            .fullName(projection.getFullName())
            .schoolName(projection.getSchoolName())
            .build();
    }

    public ScoringHistoryJpaEntity toEntity(ScoringHistoryEntry entry) {
        if (entry == null) {
            return null;
        }
        return ScoringHistoryJpaEntity.builder()
            .id(entry.getId())
            .competitionId(entry.getCompetitionId())
            .competitorId(entry.getCompetitorId())
            .scoringCriteriaId(entry.getScoringCriterionId())
            .pointsGiven(entry.getPointsGiven())
            .createdAt(entry.getCreatedAt())
            .addedByUserId(entry.getAddedByUserId())
            .replacesId(entry.getReplacesId())
            .correctedAt(entry.getCorrectedAt())
            .scoringCheckId(entry.getScoringCheckId())
            .scoringHostId(entry.getScoringHostId())
            .result(entry.getResult())
            .build();
    }

    public ScoringHistoryEntry toDomain(ScoringHistoryJpaEntity entity, String criterionName) {
        if (entity == null) {
            return null;
        }
        return ScoringHistoryEntry.builder()
            .id(entity.getId())
            .competitionId(entity.getCompetitionId())
            .competitorId(entity.getCompetitorId())
            .scoringCriterionId(entity.getScoringCriteriaId())
            .scoringCriterionName(criterionName)
            .pointsGiven(entity.getPointsGiven())
            .createdAt(entity.getCreatedAt())
            .addedByUserId(entity.getAddedByUserId())
            .replacesId(entity.getReplacesId())
            .correctedAt(entity.getCorrectedAt())
            .scoringCheckId(entity.getScoringCheckId())
            .scoringHostId(entity.getScoringHostId())
            .result(entity.getResult())
            .build();
    }

    public ScoringHistoryEntry toDomain(ScoringHistoryWithCriterionProjection projection) {
        if (projection == null) {
            return null;
        }
        return ScoringHistoryEntry.builder()
            .id(projection.id())
            .competitionId(projection.competitionId())
            .competitorId(projection.competitorId())
            .scoringCriterionId(projection.scoringCriterionId())
            .scoringCriterionName(projection.scoringCriterionName())
            .pointsGiven(projection.pointsGiven())
            .createdAt(projection.createdAt())
            .addedByUsername(projection.addedByUsername())
            .build();
    }

    public DashboardResultRow toDomain(ScoringDashboardRowProjection projection) {
        if (projection == null) {
            return null;
        }
        return new DashboardResultRow(
            projection.competitorId(),
            projection.timestamp(),
            projection.runningTotal());
    }
}
