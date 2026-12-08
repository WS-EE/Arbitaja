package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.AuditEventJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.AuditEventJpaRepository;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.port.out.audit.AuditEventRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;

@Component
@RequiredArgsConstructor
public class AuditEventPersistenceAdapter implements AuditEventRepositoryPort {

    private final AuditEventJpaRepository repository;

    @Override
    public void record(@NonNull AuditEvent event) {
        repository.save(AuditEventJpaEntity.builder()
            .occurredAt(event.getOccurredAt() != null ? event.getOccurredAt() : OffsetDateTime.now(Clock.systemUTC()))
            .actorUserId(event.getActorUserId())
            .action(event.getAction().name())
            .targetUserId(event.getTargetUserId())
            .roleId(event.getRoleId())
            .permissionId(event.getPermissionId())
            .competitionId(event.getCompetitionId())
            .details(event.getDetails())
            .build());
    }

    @Override
    public Page<AuditEvent> findPaged(AuditAction action, Integer actorUserId, Integer targetUserId, Integer roleId,
                                      Pageable pageable) {
        Specification<AuditEventJpaEntity> spec = Specification.allOf(
            equal("action", action == null ? null : action.name()),
            equal("actorUserId", actorUserId),
            equal("targetUserId", targetUserId),
            equal("roleId", roleId)
        );
        return repository.findAll(spec, pageable).map(AuditEventPersistenceAdapter::toDomain);
    }

    private static Specification<AuditEventJpaEntity> equal(String attribute, Object value) {
        return (root, query, cb) -> value == null ? null : cb.equal(root.get(attribute), value);
    }

    private static AuditEvent toDomain(AuditEventJpaEntity entity) {
        return AuditEvent.builder()
            .id(entity.getId())
            .occurredAt(entity.getOccurredAt())
            .actorUserId(entity.getActorUserId())
            .action(parseAction(entity.getAction()))
            .targetUserId(entity.getTargetUserId())
            .roleId(entity.getRoleId())
            .permissionId(entity.getPermissionId())
            .competitionId(entity.getCompetitionId())
            .details(entity.getDetails())
            .build();
    }

    private static AuditAction parseAction(String action) {
        try {
            return AuditAction.valueOf(action);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
