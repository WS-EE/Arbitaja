package com.arbitaja.backend.competition.adapter.out.persistence.competitor;

import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorPersonalDataJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorSchoolJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.mapper.CompetitorPersistenceMapper;
import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitorJpaRepository;
import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitorPersonalDataJpaRepository;
import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitorSchoolJpaRepository;
import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.model.Competitor;
import com.arbitaja.backend.competition.core.port.out.competitor.CompetitorRepositoryPort;
import jakarta.persistence.EntityManager;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Persistence adapter for competitor management.
 */
@Component
@RequiredArgsConstructor
public class CompetitorPersistenceAdapter implements CompetitorRepositoryPort {

    private final CompetitorJpaRepository competitorRepository;
    private final CompetitorPersonalDataJpaRepository personalDataRepository;
    private final CompetitorSchoolJpaRepository schoolRepository;
    private final CompetitorPersistenceMapper mapper;
    private final EntityManager entityManager;

    @Override
    public Optional<com.arbitaja.backend.competition.core.domain.model.Competitor> findById(@NonNull Integer id) {
        return competitorRepository.findById(id).map(mapper::toDomain);
    }

    @Override
    public Set<Competitor> getAllCompetitors() {
        return competitorRepository.findAll().stream()
            .map(mapper::toDomain)
            .collect(java.util.stream.Collectors.toSet());
    }

    @Override
    public boolean existsByAlias(@NonNull String alias) {
        return competitorRepository.findByAlias(alias) != null;
    }

    @Override
    public boolean existsByAliasAndIdNot(@NonNull String alias, @NonNull Integer id) {
        CompetitorJpaEntity competitor = competitorRepository.findByAlias(alias);
        return competitor != null && !id.equals(competitor.getId());
    }

    @Override
    @Transactional
    public com.arbitaja.backend.competition.core.domain.model.Competitor save(@NonNull com.arbitaja.backend.competition.core.domain.model.Competitor competitor) {
        CompetitorJpaEntity entity = mapper.toEntity(competitor);
        entity.setPersonalData(resolvePersonalData(competitor.getPersonalData()));
        return mapper.toDomain(competitorRepository.save(entity));
    }

    @Override
    public Page<Competitor> findPaged(String search, Pageable pageable) {
        String s = search == null ? "" : search;
        return competitorRepository.findBySearchTerm(s, pageable)
            .map(mapper::toDomain);
    }

    @Override
    public boolean hasScoringHistory(@NonNull Integer id) {
        return competitorRepository.existsScoringHistoryForCompetitor(id);
    }

    @Override
    public long purgeUnused(@NonNull java.util.Collection<Integer> competitorIds) {
        String ids = competitorIds.stream().map(String::valueOf)
            .collect(java.util.stream.Collectors.joining(",", "{", "}"));
        List<?> rows = entityManager.createNativeQuery("""
                SELECT c.id, c.personal_data_id FROM competitor c
                WHERE c.id = ANY(CAST(:ids AS integer[]))
                  AND NOT EXISTS (SELECT 1 FROM competitor_competition cc WHERE cc.competitor_id = c.id)
                  AND NOT EXISTS (SELECT 1 FROM scoring_history sh WHERE sh.competitor_id = c.id)
                  AND NOT EXISTS (SELECT 1 FROM scoring_history_deleted d WHERE d.competitor_id = c.id)
                  AND NOT EXISTS (SELECT 1 FROM scoring_hold h WHERE h.competitor_id = c.id)
                  AND NOT EXISTS (SELECT 1 FROM scoring_check_run r WHERE r.competitor_id = c.id)
                """)
            .setParameter("ids", ids)
            .getResultList();
        if (rows.isEmpty()) {
            return 0;
        }
        String doomed = rows.stream().map(row -> String.valueOf(((Object[]) row)[0]))
            .collect(java.util.stream.Collectors.joining(",", "{", "}"));
        String personalData = rows.stream().map(row -> ((Object[]) row)[1]).filter(java.util.Objects::nonNull)
            .map(String::valueOf).collect(java.util.stream.Collectors.joining(",", "{", "}"));
        int removed = entityManager.createNativeQuery("DELETE FROM competitor WHERE id = ANY(CAST(:ids AS integer[]))")
            .setParameter("ids", doomed)
            .executeUpdate();
        // A competitor linked to a user shares the user's personal data: the user keeps it (decisions/0017.*).
        entityManager.createNativeQuery("""
                DELETE FROM personal_data pd
                WHERE pd.id = ANY(CAST(:ids AS integer[]))
                  AND NOT EXISTS (SELECT 1 FROM "user" u WHERE u.personal_data_id = pd.id)
                  AND NOT EXISTS (SELECT 1 FROM competitor c WHERE c.personal_data_id = pd.id)
                  AND NOT EXISTS (SELECT 1 FROM signup_user s WHERE s.personal_data_id = pd.id)
                """)
            .setParameter("ids", personalData)
            .executeUpdate();
        return removed;
    }

    @Override
    @Transactional
    public void deleteById(@NonNull Integer id) {
        competitorRepository.findById(id).ifPresent(competitor -> {
            // competitor_competition rows are removed by the entity's cascade
            competitorRepository.deleteCheckRuns(id);
            competitorRepository.deleteHolds(id);
            competitorRepository.delete(competitor);
        });
    }

    private CompetitorPersonalDataJpaEntity resolvePersonalData(com.arbitaja.backend.competition.core.domain.model.CompetitorPersonalData personalData) {
        if (personalData == null) {
            throw new IllegalArgumentException("Personal data is required");
        }

        if (personalData.getId() != null) {
            CompetitorPersonalDataJpaEntity existing = personalDataRepository.findById(personalData.getId())
                .orElseThrow(() -> EntityNotFoundException.personalData(personalData.getId()));
            // Edits (spec 0020): the service passes only the fields to change, after its checks.
            if (personalData.getFullName() != null && !personalData.getFullName().isBlank()) {
                existing.setFullName(personalData.getFullName());
            }
            if (personalData.getEmail() != null && !personalData.getEmail().isBlank()) {
                existing.setEmail(personalData.getEmail());
            }
            if (personalData.getSchool() != null && personalData.getSchool().getId() != null) {
                existing.setSchool(schoolRepository.findById(personalData.getSchool().getId())
                    .orElseThrow(() -> EntityNotFoundException.school(personalData.getSchool().getId())));
            }
            return personalDataRepository.save(existing);
        }

        if (personalData.getFullName() == null || personalData.getFullName().isBlank()
            || personalData.getEmail() == null || personalData.getEmail().isBlank()) {
            throw new IllegalArgumentException("fullName and email are required when personalDataId is not provided");
        }

        CompetitorSchoolJpaEntity school = null;
        if(personalData.getSchool() != null) {
            if (personalData.getSchool().getId() != null) {
                school = schoolRepository.findById(personalData.getSchool().getId())
                    .orElseThrow(() -> EntityNotFoundException.school(personalData.getSchool().getId()));
            } else if (personalData.getSchool().getName() != null && !personalData.getSchool().getName().isBlank()) {
                school = schoolRepository.findByName(personalData.getSchool().getName())
                    .orElseGet(() -> schoolRepository.save(CompetitorSchoolJpaEntity.builder()
                        .name(personalData.getSchool().getName())
                        .build()));
            } else {
                throw new IllegalArgumentException("schoolId or schoolName is required when personalDataId is not provided");
            }
        }

        return personalDataRepository.save(mapper.toNewPersonalDataEntity(personalData, school));
    }
}



