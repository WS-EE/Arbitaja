package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringCriterionJpaEntity;
import com.arbitaja.backend.scoring.adapter.out.persistence.mapper.ScoringPersistenceMapper;
import com.arbitaja.backend.scoring.adapter.out.persistence.repository.ScoringCriterionJpaRepository;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.port.out.criterion.ScoringCriterionRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Persistence adapter for scoring criterion storage.
 */
@Component
@RequiredArgsConstructor
public class ScoringCriterionPersistenceAdapter implements ScoringCriterionRepositoryPort {

    private final ScoringCriterionJpaRepository scoringCriterionRepository;
    private final ScoringPersistenceMapper mapper;

    @Override
    public List<ScoringCriterion> findAll() {
        return scoringCriterionRepository.findAll().stream().map(mapper::toDomain).toList();
    }

    @Override
    public Optional<ScoringCriterion> findById(@NonNull Integer id) {
        return scoringCriterionRepository.findById(id).map(mapper::toDomain);
    }

    @Override
    public ScoringCriterion save(@NonNull ScoringCriterion criterion) {
        ScoringCriterionJpaEntity entity = mapper.toEntity(criterion);
        ScoringCriterionJpaEntity saved = scoringCriterionRepository.save(entity);
        return mapper.toDomain(saved);
    }

    @Override
    public boolean hasScoringHistory(@NonNull Integer id) {
        return scoringCriterionRepository.existsScoringHistoryForCriterion(id);
    }

    @Override
    public long countChecks(@NonNull Integer id) {
        return scoringCriterionRepository.countChecksForCriterion(id);
    }

    @Override
    public void deleteById(@NonNull Integer id) {
        scoringCriterionRepository.deleteCompetitionLinks(id);
        scoringCriterionRepository.deleteById(id);
    }

    @Override
    public Optional<RecordedScore> findHighestRecoverableScore(@NonNull Integer criterionId) {
        return scoringCriterionRepository.findHighestRecoverableScore(criterionId).stream()
            .findFirst()
            .map(row -> new RecordedScore(NativeValues.decimal(row[0]), NativeValues.text(row[1])));
    }

    @Override
    public List<FrozenCompetition> findArchivedOrDeletedCompetitionsLinking(@NonNull Integer criterionId) {
        return scoringCriterionRepository.findArchivedOrDeletedCompetitionsLinking(criterionId).stream()
            .map(row -> new FrozenCompetition(NativeValues.text(row[0]), NativeValues.instant(row[1])))
            .toList();
    }

    @Override
    public Page<ScoringCriterion> findPaged(String search, Pageable pageable) {
        String s = search == null ? "" : search;
        return scoringCriterionRepository.findByNameContainingIgnoreCase(s, pageable)
            .map(mapper::toDomain);
    }
}
