package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.UserJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.mapper.PersistenceMapper;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.PersonalDataJpaRepository;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.UserJpaRepository;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.UserRoleJpaRepository;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Persistence adapter implementing UserRepositoryPort.
 * Translates between domain models and JPA entities.
 */
@Component
@RequiredArgsConstructor
public class UserPersistenceAdapter implements UserRepositoryPort {

    private final UserJpaRepository userJpaRepository;
    private final PersonalDataJpaRepository personalDataJpaRepository;
    private final PersistenceMapper mapper;
    private final UserRoleJpaRepository userRoleJpaRepository;

    @Override
    public Optional<Integer> findIdByUsername(@NonNull String username) {
        return userJpaRepository.findIdByUsername(username);
    }

    @Override
    public Optional<User> findById(@NonNull Integer id) {
        return userJpaRepository.findById(id)
            .map(mapper::toDomain);
    }

    @Override
    public List<User> findByEmailIgnoreCase(@NonNull String email) {
        return userJpaRepository.findByEmailIgnoreCase(email).stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<User> findByFullNameIgnoreCase(@NonNull String fullName) {
        return userJpaRepository.findByFullNameIgnoreCase(fullName).stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<LinkedCompetitorRef> unlinkCompetitorsKeepingData(@NonNull Integer userId) {
        List<LinkedCompetitorRef> linked = userJpaRepository.findLinkedCompetitors(userId).stream()
            .map(row -> new LinkedCompetitorRef(NativeValues.integer(row[0]), NativeValues.text(row[1])))
            .toList();
        if (!linked.isEmpty()) {
            userJpaRepository.copyUserDataToLinkedCompetitors(userId);
            userJpaRepository.unlinkCompetitors(userId);
        }
        return linked;
    }

    @Override
    public Optional<User> findByUsername(@NonNull String username) {
        return userJpaRepository.findByUsername(username)
            .map(mapper::toDomain);
    }

    @Override
    public List<User> findAll() {
        return userJpaRepository.findAll().stream()
            .map(mapper::toDomain)
            .collect(Collectors.toList());
    }

    @Override
    public User save(@NonNull User user) {
        // Saves the user's own columns only; role assignments go through UserRoleRepositoryPort.
        UserJpaEntity entity = user.getId() == null
            ? mapper.toEntity(user)
            : userJpaRepository.findById(user.getId()).orElseGet(() -> mapper.toEntity(user));
        entity.setUsername(user.getUsername());
        entity.setSaltedPassword(user.getSaltedPassword());
        entity.setLoginEnabled(user.isLoginEnabled());
        // Reattach existing personal data via managed reference to avoid transient association errors on persist.
        if (user.getPersonalData() == null) {
            entity.setPersonalData(null);
        } else if (user.getPersonalData().getId() != null) {
            entity.setPersonalData(personalDataJpaRepository.getReferenceById(user.getPersonalData().getId()));
        }

        User saved = mapper.toDomain(userJpaRepository.save(entity));
        // The entity's assignments may predate assignments made earlier in this transaction (the
        // caller added them to the domain user), so return the caller's: they came from here.
        saved.setUserRoles(user.getUserRoles() == null ? new java.util.HashSet<>() : new java.util.HashSet<>(user.getUserRoles()));
        return saved;
    }

    @Override
    public void delete(@NonNull User user) {
        // The user's own assignments go with them (UserJpaEntity.userRoles doesn't cascade).
        userRoleJpaRepository.deleteAssignmentsOfUser(user.getId());
        userJpaRepository.deleteById(user.getId());
    }

    @Override
    public List<String> findOrganizedCompetitionNames(@NonNull Integer userId) {
        return userJpaRepository.findOrganizedCompetitionNames(userId);
    }

    @Override
    public List<DeletedCompetitionRef> findOrganizedDeletedCompetitions(@NonNull Integer userId) {
        return userJpaRepository.findOrganizedDeletedCompetitions(userId).stream()
            .map(row -> new DeletedCompetitionRef(NativeValues.text(row[0]), NativeValues.instant(row[1])))
            .toList();
    }

    @Override
    public Optional<AgentRef> findAgentOfAccount(@NonNull Integer userId) {
        return userJpaRepository.findAgentOfAccount(userId).stream()
            .map(row -> new AgentRef(NativeValues.text(row[0]), NativeValues.text(row[1])))
            .findFirst();
    }


    @Override
    public boolean hasRecordedScores(@NonNull Integer userId) {
        return userJpaRepository.existsScoringHistoryAddedBy(userId);
    }

    @Override
    public boolean existsByUsername(@NonNull String username) {
        return userJpaRepository.existsByUsername(username);
    }

    @Override
    public Page<User> findPaged(String search, Pageable pageable) {
        return userJpaRepository.findBySearchTerm(search == null ? "" : search, pageable)
            .map(mapper::toDomain);
    }
}

