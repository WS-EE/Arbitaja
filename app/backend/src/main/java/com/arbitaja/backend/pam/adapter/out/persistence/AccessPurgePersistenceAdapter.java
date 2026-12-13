package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

import com.arbitaja.backend.pam.core.port.out.purge.AccessPurgeRepositoryPort;
import jakarta.persistence.EntityManager;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The purge's deletes of access rows in native SQL (spec 0024), in foreign-key order.
 */
@Component
@RequiredArgsConstructor
public class AccessPurgePersistenceAdapter implements AccessPurgeRepositoryPort {

    /** Statements over the script users in {@code :ids}, children first. */
    private static final List<String> SCRIPT_USER_DELETES = List.of(
        "UPDATE user_role SET granted_by_user_id = NULL WHERE granted_by_user_id = ANY(CAST(:ids AS integer[]))",
        "UPDATE api_key SET created_by_user_id = NULL WHERE created_by_user_id = ANY(CAST(:ids AS integer[]))",
        "DELETE FROM user_role WHERE user_id = ANY(CAST(:ids AS integer[]))",
        "DELETE FROM api_key WHERE user_id = ANY(CAST(:ids AS integer[]))",
        "DELETE FROM \"user\" WHERE id = ANY(CAST(:ids AS integer[]))");

    private final EntityManager entityManager;

    @Override
    public void deleteRoleAssignmentsAndKeysIn(@NonNull Integer competitionId) {
        entityManager.createNativeQuery("DELETE FROM user_role WHERE competition_id = :id")
            .setParameter("id", competitionId).executeUpdate();
        entityManager.createNativeQuery("DELETE FROM api_key WHERE competition_id = :id")
            .setParameter("id", competitionId).executeUpdate();
    }

    @Override
    public void deleteScriptUsers(@NonNull Collection<Integer> userIds) {
        // Only users whose password login is off: an agent's user is a script account (spec 0023).
        List<?> rows = entityManager.createNativeQuery("""
                SELECT id, personal_data_id FROM "user"
                WHERE id = ANY(CAST(:ids AS integer[])) AND login_enabled = false
                """)
            .setParameter("ids", array(userIds))
            .getResultList();
        if (rows.isEmpty()) {
            return;
        }
        List<Integer> users = rows.stream().map(row -> NativeValues.integer(((Object[]) row)[0])).toList();
        List<Integer> personalData = rows.stream().map(row -> ((Object[]) row)[1])
            .filter(java.util.Objects::nonNull).map(id -> NativeValues.integer(id)).toList();
        for (String statement : SCRIPT_USER_DELETES) {
            entityManager.createNativeQuery(statement).setParameter("ids", array(users)).executeUpdate();
        }
        if (!personalData.isEmpty()) {
            entityManager.createNativeQuery("""
                    DELETE FROM personal_data pd
                    WHERE pd.id = ANY(CAST(:ids AS integer[]))
                      AND NOT EXISTS (SELECT 1 FROM "user" u WHERE u.personal_data_id = pd.id)
                      AND NOT EXISTS (SELECT 1 FROM competitor c WHERE c.personal_data_id = pd.id)
                      AND NOT EXISTS (SELECT 1 FROM signup_user s WHERE s.personal_data_id = pd.id)
                    """)
                .setParameter("ids", array(personalData))
                .executeUpdate();
        }
    }

    private static String array(Collection<Integer> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}"));
    }
}
