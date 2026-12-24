package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.ApiKeyJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.ApiKeyJpaRepository;
import com.arbitaja.backend.pam.core.domain.enums.ApiKeyState;
import com.arbitaja.backend.pam.core.domain.model.ApiKey;
import com.arbitaja.backend.pam.core.domain.model.ApiKeyKind;
import com.arbitaja.backend.pam.core.port.out.apikey.ApiKeyRepositoryPort;
import jakarta.persistence.EntityManager;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class ApiKeyPersistenceAdapter implements ApiKeyRepositoryPort {

    private static final Duration LAST_USED_RESOLUTION = Duration.ofMinutes(1);

    private final ApiKeyJpaRepository repository;
    private final EntityManager entityManager;

    @Override
    public ApiKey create(@NonNull ApiKey key, @NonNull String keyHash) {
        ApiKeyJpaEntity saved = repository.saveAndFlush(ApiKeyJpaEntity.builder()
            .userId(key.getUserId())
            .name(key.getName())
            .keyHash(keyHash)
            .keyPrefix(key.getKeyPrefix())
            .competitionId(key.getCompetitionId())
            .kind(key.getKind().value())
            .createdByUserId(key.getCreatedByUserId())
            .createdAt(key.getCreatedAt())
            .expiresAt(key.getExpiresAt())
            .build());
        // Refresh so the formulas (owner, creator and competition names) are filled.
        entityManager.refresh(saved);
        return toDomain(saved);
    }

    @Override
    public Optional<ApiKey> findById(@NonNull Integer id) {
        return repository.findById(id).map(ApiKeyPersistenceAdapter::toDomain);
    }

    @Override
    public Optional<ApiKey> findByHash(@NonNull String keyHash) {
        return repository.findByKeyHash(keyHash).map(ApiKeyPersistenceAdapter::toDomain);
    }

    @Override
    public List<ApiKey> findByUserId(@NonNull Integer userId) {
        return repository.findByUserIdOrderByCreatedAtDescIdDesc(userId).stream()
            .map(ApiKeyPersistenceAdapter::toDomain)
            .toList();
    }

    @Override
    public long countActiveForUpdate(@NonNull Integer userId, @NonNull Instant now) {
        // A separate count sees all keys committed while we waited for the owner.
        repository.lockOwner(userId);
        return repository.countActive(userId, now);
    }

    @Override
    public void revoke(@NonNull Integer id, @NonNull Instant at) {
        repository.revoke(id, at);
    }

    @Override
    public void markUsed(@NonNull Integer id, @NonNull Instant at) {
        repository.markUsed(id, at, at.minus(LAST_USED_RESOLUTION));
    }

    @Override
    public Page<ApiKey> findPaged(Integer ownerUserId, Integer competitionId, ApiKeyState state,
                                  @NonNull Instant now, Pageable pageable) {
        Specification<ApiKeyJpaEntity> spec = Specification.allOf(
            (root, query, cb) -> ownerUserId == null ? null : cb.equal(root.get("userId"), ownerUserId),
            (root, query, cb) -> competitionId == null ? null : cb.equal(root.get("competitionId"), competitionId),
            (root, query, cb) -> {
                if (state == null) {
                    return null;
                }
                return switch (state) {
                    case REVOKED -> cb.isNotNull(root.get("revokedAt"));
                    case EXPIRED -> cb.and(cb.isNull(root.get("revokedAt")),
                        cb.lessThanOrEqualTo(root.get("expiresAt"), now));
                    case ACTIVE -> cb.and(cb.isNull(root.get("revokedAt")),
                        cb.greaterThan(root.get("expiresAt"), now));
                };
            });
        return repository.findAll(spec, pageable).map(ApiKeyPersistenceAdapter::toDomain);
    }

    @Override
    public void deleteKeysOfUser(@NonNull Integer userId) {
        repository.clearCreator(userId);
        repository.deleteByOwner(userId);
    }

    @Override
    public void revokeOtherAgentKeys(@NonNull Integer userId, @NonNull Integer keptKeyId, @NonNull Instant at) {
        repository.revokeOtherAgentKeys(userId, keptKeyId, at);
    }

    @Override
    public Optional<String> findCompetitionName(@NonNull Integer competitionId) {
        return repository.findCompetitionName(competitionId);
    }

    private static ApiKey toDomain(ApiKeyJpaEntity entity) {
        return ApiKey.builder()
            .id(entity.getId())
            .userId(entity.getUserId())
            .ownerUsername(entity.getOwnerUsername())
            .name(entity.getName())
            .keyPrefix(entity.getKeyPrefix())
            .competitionId(entity.getCompetitionId())
            .competitionName(entity.getCompetitionName())
            .kind(entity.getKind() == null ? ApiKeyKind.SCORE : ApiKeyKind.of(entity.getKind()))
            .createdByUserId(entity.getCreatedByUserId())
            .createdByUsername(entity.getCreatedByUsername())
            .createdAt(entity.getCreatedAt())
            .expiresAt(entity.getExpiresAt())
            .lastUsedAt(entity.getLastUsedAt())
            .revokedAt(entity.getRevokedAt())
            .build();
    }
}
