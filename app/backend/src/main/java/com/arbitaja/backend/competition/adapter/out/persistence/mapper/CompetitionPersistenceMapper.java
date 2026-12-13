package com.arbitaja.backend.competition.adapter.out.persistence.mapper;

import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitionJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitionOrganizerJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitionCompetitorPersonJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorPersonalDataJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorSchoolJpaEntity;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.CompetitionCompetitor;
import com.arbitaja.backend.competition.core.domain.model.CompetitionOrganizer;
import com.arbitaja.backend.competition.core.domain.model.CompetitorPersonalData;
import com.arbitaja.backend.competition.core.domain.model.School;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Maps between competition persistence entities and competition management domain models.
 */
@Component
public class CompetitionPersistenceMapper {

    public Competition toDomain(CompetitionJpaEntity entity) {
        if (entity == null) {
            return null;
        }

        return Competition.builder()
            .id(entity.getId())
            .name(entity.getName())
            .startTime(entity.getStartTime())
            .endTime(entity.getEndTime())
            .scoreShowtime(entity.getScoreShowtime())
            .publishScores(entity.getPublishScores())
            .organizer(toDomain(entity.getOrganizer()))
            .archivedAt(entity.getArchivedAt())
            .archivedByUsername(entity.getArchivedBy() != null ? entity.getArchivedBy().getUsername() : null)
            .competitors(toDomainCompetitors(entity.getCompetitorPeople()))
            .build();
    }

    public Competition toDomain(
        CompetitionJpaEntity entity,
        Set<CompetitionCompetitor> competitors
    ) {
        Competition domain = toDomain(entity);
        domain.setCompetitors(competitors);
        return domain;
    }

    public CompetitionJpaEntity toEntity(
        Competition domain,
        CompetitionOrganizerJpaEntity organizer
    ) {
        CompetitionJpaEntity competition = new CompetitionJpaEntity();
        if (domain.getId() != null) {
            competition.setId(domain.getId());
        }
        competition.setName(domain.getName());
        competition.setStartTime(domain.getStartTime());
        competition.setEndTime(domain.getEndTime());
        competition.setScoreShowtime(domain.getScoreShowtime());
        competition.setPublishScores(domain.getPublishScores());
        competition.setOrganizer(organizer);
        return competition;
    }

    public CompetitionOrganizer toDomain(CompetitionOrganizerJpaEntity user) {
        if (user == null) {
            return null;
        }
        String fullName = user.getPersonalData() != null ? user.getPersonalData().getFullName() : null;
        return CompetitionOrganizer.builder()
            .id(user.getId())
            .fullName(fullName)
            .username(user.getUsername())
            .build();
    }

    public Set<CompetitionCompetitor> toDomainCompetitors(java.util.Collection<CompetitionCompetitorPersonJpaEntity> people) {
        return people.stream()
            .map(this::toDomain)
            .collect(Collectors.toSet());
    }

    public CompetitorPersonalData toDomain(CompetitorPersonalDataJpaEntity personalData) {
        if (personalData == null) {
            return null;
        }
        return CompetitorPersonalData.builder()
            .id(personalData.getId())
            .fullName(personalData.getFullName())
            .email(personalData.getEmail())
            .school(toDomain(personalData.getSchool()))
            .build();
    }

    private School toDomain(CompetitorSchoolJpaEntity school) {
        if (school == null) {
            return null;
        }
        return School.builder()
            .id(school.getId())
            .name(school.getName())
            .build();
    }

    /** What the competition shows for a competitor (spec 0034): kept data, else the linked user's, else its own. */
    public CompetitionCompetitor toDomain(CompetitionCompetitorPersonJpaEntity person) {
        return CompetitionCompetitor.builder()
            .id(person.getCompetitorId())
            .fullName(person.getFullName())
            .alias(person.getAlias())
            .publicDisplayNameType(person.getPublicDisplayNameType())
            .personalData(CompetitorPersonalData.builder()
                .fullName(person.getFullName())
                .email(person.getEmail())
                .school(person.getSchoolId() == null ? null
                    : School.builder().id(person.getSchoolId()).name(person.getSchoolName()).build())
                .build())
            .userId(person.getUserId())
            .displayName(person.getDisplayName())
            .build();
    }
}

