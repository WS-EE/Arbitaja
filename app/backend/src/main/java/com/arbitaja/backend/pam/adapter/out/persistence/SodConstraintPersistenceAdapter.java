package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.pam.core.domain.enums.SodKind;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import com.arbitaja.backend.pam.core.domain.model.SodConstraint;
import com.arbitaja.backend.pam.core.port.out.sod.SodConstraintRepositoryPort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** sod_constraint and sod_constraint_role, read and written with native SQL (no JPA entities map them). */
@Component
@RequiredArgsConstructor
public class SodConstraintPersistenceAdapter implements SodConstraintRepositoryPort {

    @PersistenceContext
    private EntityManager entityManager;

    private static final String SELECT = """
        SELECT c.id, c.name, c.kind, c.cardinality, c.created_at, c.changed_at, r.id, r.name
        FROM sod_constraint c
        LEFT JOIN sod_constraint_role cr ON cr.sod_constraint_id = c.id
        LEFT JOIN role r ON r.id = cr.role_id
        """;

    @Override
    public List<SodConstraint> findAll() {
        return load(SELECT + " ORDER BY c.name, r.name", Map.of());
    }

    @Override
    public List<SodConstraint> findByKind(@NonNull SodKind kind) {
        return load(SELECT + " WHERE c.kind = :kind ORDER BY c.name, r.name", Map.of("kind", kind.dbValue()));
    }

    @Override
    public Optional<SodConstraint> findById(@NonNull Integer id) {
        return load(SELECT + " WHERE c.id = :id ORDER BY r.name", Map.of("id", id)).stream().findFirst();
    }

    @Override
    public boolean existsByName(@NonNull String name, Integer excludingId) {
        Number count = (Number) entityManager.createNativeQuery(
                "SELECT COUNT(*) FROM sod_constraint WHERE lower(name) = lower(:name) AND id <> COALESCE(CAST(:id AS integer), -1)")
            .setParameter("name", name)
            .setParameter("id", excludingId)
            .getSingleResult();
        return count.longValue() > 0;
    }

    @Override
    public Integer save(Integer id, @NonNull String name, @NonNull SodKind kind, int cardinality, @NonNull Set<Integer> roleIds) {
        Integer savedId = id;
        if (id == null) {
            savedId = ((Number) entityManager.createNativeQuery(
                    "INSERT INTO sod_constraint (name, kind, cardinality) VALUES (:name, :kind, :cardinality) RETURNING id")
                .setParameter("name", name)
                .setParameter("kind", kind.dbValue())
                .setParameter("cardinality", cardinality)
                .getSingleResult()).intValue();
        } else {
            entityManager.createNativeQuery(
                    "UPDATE sod_constraint SET name = :name, kind = :kind, cardinality = :cardinality, changed_at = now() WHERE id = :id")
                .setParameter("name", name)
                .setParameter("kind", kind.dbValue())
                .setParameter("cardinality", cardinality)
                .setParameter("id", id)
                .executeUpdate();
            entityManager.createNativeQuery("DELETE FROM sod_constraint_role WHERE sod_constraint_id = :id")
                .setParameter("id", id)
                .executeUpdate();
        }
        for (Integer roleId : roleIds) {
            entityManager.createNativeQuery("INSERT INTO sod_constraint_role (sod_constraint_id, role_id) VALUES (:id, :roleId)")
                .setParameter("id", savedId)
                .setParameter("roleId", roleId)
                .executeUpdate();
        }
        return savedId;
    }

    @Override
    public void delete(@NonNull Integer id) {
        entityManager.createNativeQuery("DELETE FROM sod_constraint_role WHERE sod_constraint_id = :id")
            .setParameter("id", id).executeUpdate();
        entityManager.createNativeQuery("DELETE FROM sod_constraint WHERE id = :id")
            .setParameter("id", id).executeUpdate();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> findNamesContainingRole(@NonNull Integer roleId) {
        return entityManager.createNativeQuery("""
                SELECT c.name FROM sod_constraint c JOIN sod_constraint_role cr ON cr.sod_constraint_id = c.id
                WHERE cr.role_id = :roleId ORDER BY c.name""")
            .setParameter("roleId", roleId)
            .getResultList();
    }

    @SuppressWarnings("unchecked")
    private List<SodConstraint> load(String sql, Map<String, Object> parameters) {
        var query = entityManager.createNativeQuery(sql);
        parameters.forEach(query::setParameter);
        List<Object[]> rows = query.getResultList();
        Map<Integer, Object[]> heads = new LinkedHashMap<>();
        Map<Integer, List<RoleRef>> roles = new LinkedHashMap<>();
        for (Object[] row : rows) {
            Integer id = ((Number) row[0]).intValue();
            heads.putIfAbsent(id, row);
            List<RoleRef> members = roles.computeIfAbsent(id, key -> new ArrayList<>());
            if (row[6] != null) {
                members.add(new RoleRef(((Number) row[6]).intValue(), (String) row[7]));
            }
        }
        List<SodConstraint> result = new ArrayList<>();
        heads.forEach((id, row) -> result.add(new SodConstraint(id, (String) row[1], SodKind.fromDbValue((String) row[2]),
            ((Number) row[3]).intValue(), List.copyOf(roles.get(id)), toInstant(row[4]), toInstant(row[5]))));
        return result;
    }

    private static Instant toInstant(Object value) {
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof OffsetDateTime offset) {
            return offset.toInstant();
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        return null;
    }
}
