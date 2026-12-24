package com.arbitaja.backend.competition.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitionJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitionOrganizerJpaEntity;
import com.arbitaja.backend.competition.adapter.out.persistence.mapper.CompetitionPersistenceMapper;
import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitionJpaRepository;
import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitionOrganizerJpaRepository;
import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.CompetitionUse;
import com.arbitaja.backend.competition.core.domain.model.DeletedCompetition;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionCompetitorQueryPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import jakarta.persistence.EntityManager;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persistence adapter for competition aggregate storage.
 */
@Component
@RequiredArgsConstructor
public class CompetitionPersistenceAdapter implements CompetitionRepositoryPort {

    private final CompetitionJpaRepository competitionRepository;
    private final CompetitionOrganizerJpaRepository organizerRepository;
    private final CompetitionCompetitorQueryPort competitionCompetitorQuery;
    private final CompetitionPersistenceMapper mapper;
    private final Clock clock;
    private final EntityManager entityManager;

    @Override
    public List<Competition> findAll() {
        return competitionRepository.findAllByDeletedAtIsNull().stream().map(mapper::toDomain).toList();
    }

    @Override
    public Optional<Competition> findById(@NonNull Integer id) {
        return competitionRepository.findByIdAndDeletedAtIsNull(id).map(mapper::toDomain);
    }

    @Override
    public List<Competition> findByCompetitorId(@NonNull Integer competitorId) {
        return competitionRepository.findByCompetitorId(competitorId).stream().map(mapper::toDomain).toList();
    }

    @Override
    public Optional<Competition> findByName(@NonNull String name) {
        return Optional.ofNullable(competitionRepository.findByNameAndDeletedAtIsNull(name)).map(mapper::toDomain);
    }

    @Override
    public boolean existsByName(@NonNull String name) {
        return competitionRepository.findByNameAndDeletedAtIsNull(name) != null;
    }

    @Override
    public boolean existsByNameAndIdNot(@NonNull String name, @NonNull Integer id) {
        CompetitionJpaEntity byName = competitionRepository.findByNameAndDeletedAtIsNull(name);
        return byName != null && !id.equals(byName.getId());
    }

    @Override
    public Optional<Instant> findDeletionOfName(@NonNull String name) {
        return competitionRepository.findByName(name).stream()
            .map(CompetitionJpaEntity::getDeletedAt)
            .filter(java.util.Objects::nonNull)
            .findFirst();
    }

    @Override
    public Optional<Competition> findForUpdate(@NonNull Integer id) {
        return lockIncludingDeleted(id).filter(row -> row.getDeletedAt() == null).map(mapper::toDomain);
    }

    @Override
    public Optional<Competition> findDeletedForUpdate(@NonNull Integer id) {
        return lockIncludingDeleted(id).filter(row -> row.getDeletedAt() != null).map(mapper::toDomain);
    }

    private Optional<CompetitionJpaEntity> lockIncludingDeleted(Integer id) {
        // A request may have read the entity before waiting for a competing write. Refresh only
        // this row under the lock so both the decision and Hibernate's eventual update use its current state.
        return competitionRepository.lockIncludingDeleted(id).map(lockedId -> {
            CompetitionJpaEntity row = competitionRepository.getReferenceById(lockedId);
            entityManager.refresh(row);
            return row;
        });
    }

    @Override
    public Optional<String> lockDeletedForPurge(@NonNull Integer id, @NonNull Instant cutoff) {
        return competitionRepository.lockDeletedForPurge(id, cutoff);
    }

    @Override
    public Page<DeletedCompetition> findDeleted(Pageable pageable) {
        return competitionRepository.findDeleted(pageable).map(row -> new DeletedCompetition(
            NativeValues.integer(row[0]),
            NativeValues.text(row[1]),
            NativeValues.instant(row[2]),
            NativeValues.text(row[3]),
            NativeValues.longValue(row[4]),
            null));
    }

    @Override
    public long countScores(@NonNull Integer id) {
        return competitionRepository.countScores(id);
    }

    @Override
    public void markArchived(@NonNull Integer id, Integer userId, @NonNull Instant at) {
        CompetitionJpaEntity entity = live(id);
        entity.setArchivedAt(at);
        entity.setArchivedByUserId(userId);
        // the read-only relation isn't written; set it so this transaction sees who archived
        entity.setArchivedBy(userId == null ? null : organizerRepository.findById(userId).orElse(null));
        competitionRepository.saveAndFlush(entity);
    }

    @Override
    public void clearArchived(@NonNull Integer id) {
        CompetitionJpaEntity entity = live(id);
        entity.setArchivedAt(null);
        entity.setArchivedByUserId(null);
        entity.setArchivedBy(null);
        competitionRepository.saveAndFlush(entity);
    }

    @Override
    public void markDeleted(@NonNull Integer id, Integer userId, @NonNull Instant at) {
        CompetitionJpaEntity entity = live(id);
        entity.setDeletedAt(at);
        entity.setDeletedByUserId(userId);
        competitionRepository.saveAndFlush(entity);
    }

    @Override
    public void clearDeleted(@NonNull Integer id) {
        CompetitionJpaEntity entity = competitionRepository.findByIdAndDeletedAtIsNotNull(id)
            .orElseThrow(() -> EntityNotFoundException.competition(id));
        entity.setDeletedAt(null);
        entity.setDeletedByUserId(null);
        competitionRepository.saveAndFlush(entity);
    }

    @Override
    public List<CompetitionUse> findArchivedOrDeletedOfCompetitor(@NonNull Integer competitorId) {
        return competitionRepository.findArchivedOrDeletedOfCompetitor(competitorId).stream()
            .map(row -> new CompetitionUse(NativeValues.integer(row[0]), NativeValues.text(row[1]), NativeValues.instant(row[2]),
                NativeValues.instant(row[3])))
            .toList();
    }

    @Override
    public List<Integer> findDeletedBefore(@NonNull Instant cutoff) {
        return competitionRepository.findDeletedBefore(cutoff);
    }

    @Override
    public List<Integer> purge(@NonNull Integer id) {
        List<Integer> members = competitionRepository.findMemberIds(id);
        competitionRepository.deleteMemberships(id);
        competitionRepository.deleteCriterionLinks(id);
        competitionRepository.deleteApiKeys(id);
        competitionRepository.deleteRow(id);
        return members;
    }

    private CompetitionJpaEntity live(Integer id) {
        return competitionRepository.findByIdAndDeletedAtIsNull(id)
            .orElseThrow(() -> EntityNotFoundException.competition(id));
    }


    @Override
    public Competition save(@NonNull Competition competition) {
        CompetitionOrganizerJpaEntity organizer = resolveOrganizer(competition);

        CompetitionJpaEntity persisted = competition.getId() == null
            ? insert(competition, organizer)
            : update(competition, organizer);

        return mapper.toDomain(persisted, competitionCompetitorQuery.findByCompetitionId(persisted.getId()));
    }

    @Override
    public long countRoleAssignments(@NonNull Integer id) {
        return competitionRepository.countRoleAssignments(id);
    }

    @Override
    public long countActiveApiKeys(@NonNull Integer id) {
        return competitionRepository.countActiveApiKeys(id);
    }

    @Override
    public Page<Competition> findPaged(String search, Pageable pageable) {
        return findPaged(search, null, pageable);
    }

    @Override
    public Page<Competition> findPaged(String search, String status, Pageable pageable) {
        String s = search == null ? "" : search;
        String st = (status == null || status.isBlank()) ? "ALL" : status.toUpperCase();
        Timestamp now = Timestamp.from(clock.instant());
        return competitionRepository.findBySearchAndStatus(s, st, now, pageable)
            .map(mapper::toDomain);
    }

    private CompetitionOrganizerJpaEntity resolveOrganizer(Competition competition) {
        if (competition.getOrganizer() == null || competition.getOrganizer().getId() == null) {
            return null;
        }
        return organizerRepository.findById(competition.getOrganizer().getId())
            .orElseThrow(() -> new IllegalArgumentException(
                "Organizer not found for id: " + competition.getOrganizer().getId()));
    }

    private CompetitionJpaEntity insert(Competition competition, CompetitionOrganizerJpaEntity organizer) {
        CompetitionJpaEntity entity = mapper.toEntity(competition, organizer);
        return competitionRepository.save(entity);
    }

    /**
     * Loads the existing row and patches only the scalar columns. Avoids re-attaching the
     * empty {@code competitorCompetitions} collection from a freshly built entity, which
     * previously triggered orphan-removal and deleted every competitor link.
     */
    private CompetitionJpaEntity update(Competition competition, CompetitionOrganizerJpaEntity organizer) {
        CompetitionJpaEntity existing = competitionRepository.findByIdAndDeletedAtIsNull(competition.getId())
            .orElseThrow(() -> EntityNotFoundException.competition(competition.getId()));

        existing.setName(competition.getName());
        existing.setStartTime(competition.getStartTime());
        existing.setEndTime(competition.getEndTime());
        existing.setScoreShowtime(competition.getScoreShowtime());
        existing.setPublishScores(competition.getPublishScores());
        existing.setOrganizer(organizer);

        return competitionRepository.save(existing);
    }
}
