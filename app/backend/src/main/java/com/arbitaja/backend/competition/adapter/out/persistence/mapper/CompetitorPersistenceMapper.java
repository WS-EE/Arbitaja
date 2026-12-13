package com.arbitaja.backend.competition.adapter.out.persistence.mapper;

import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorPersonJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorPersonalDataJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorSchoolJpaEntity;
import com.arbitaja.backend.competition.core.domain.model.CompetitorPersonalData;
import com.arbitaja.backend.competition.core.domain.model.School;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;

/**
 * Maps between competitor persistence entities and the competition-management domain model.
 */
@Component
public class CompetitorPersistenceMapper {

    public com.arbitaja.backend.competition.core.domain.model.Competitor toDomain(CompetitorJpaEntity entity) {
        if (entity == null) {
            return null;
        }

        return com.arbitaja.backend.competition.core.domain.model.Competitor.builder()
            .id(entity.getId())
            .alias(entity.getAlias())
            .publicDisplayNameType(entity.getPublicDisplayNameType())
            .personalData(toDomain(entity.getPersonalData()))
            .build();
    }

    /** From the {@code competitor_person} view: the current data, the linked user's when linked (spec 0034). */
    public com.arbitaja.backend.competition.core.domain.model.Competitor toDomain(CompetitorPersonJpaEntity person) {
        if (person == null) {
            return null;
        }
        return com.arbitaja.backend.competition.core.domain.model.Competitor.builder()
            .id(person.getCompetitorId())
            .alias(person.getAlias())
            .publicDisplayNameType(person.getPublicDisplayNameType())
            .personalData(CompetitorPersonalData.builder()
                .id(person.getPersonalDataId())
                .fullName(person.getFullName())
                .email(person.getEmail())
                .school(person.getSchoolId() == null ? null
                    : School.builder().id(person.getSchoolId()).name(person.getSchoolName()).build())
                .build())
            .userId(person.getUserId())
            .username(person.getLinkedUser() == null ? null : person.getLinkedUser().getUsername())
            .build();
    }

    public CompetitorJpaEntity toEntity(com.arbitaja.backend.competition.core.domain.model.Competitor domain) {
        CompetitorJpaEntity entity = new CompetitorJpaEntity();
        entity.setId(domain.getId());
        entity.setAlias(domain.getAlias());
        entity.setPublicDisplayNameType(domain.getPublicDisplayNameType());
        entity.setUserId(domain.getUserId());
        return entity;
    }

    public CompetitorPersonalData toDomain(CompetitorPersonalDataJpaEntity entity) {
        if (entity == null) {
            return null;
        }
        return CompetitorPersonalData.builder()
            .id(entity.getId())
            .fullName(entity.getFullName())
            .email(entity.getEmail())
            .school(toDomain(entity.getSchool()))
            .build();
    }

    public School toDomain(CompetitorSchoolJpaEntity school) {
        if(school == null) {
            return null;
        }
        return School.builder()
            .id(school.getId())
            .name(school.getName())
            .build();
    }

    public CompetitorPersonalDataJpaEntity toNewPersonalDataEntity(CompetitorPersonalData domain, CompetitorSchoolJpaEntity school,
                                                                   Instant createdAt) {
        CompetitorPersonalDataJpaEntity entity = new CompetitorPersonalDataJpaEntity();
        entity.setFullName(domain.getFullName());
        entity.setEmail(domain.getEmail());
        entity.setSchool(school);
        entity.setCreatedAt(Timestamp.from(createdAt));
        return entity;
    }
}

