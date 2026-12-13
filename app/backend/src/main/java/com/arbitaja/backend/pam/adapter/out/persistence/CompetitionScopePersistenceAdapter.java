package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import jakarta.persistence.EntityManager;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Reads the competition tables with native queries: PAM has no entities for them
 * (decisions/0002.*), and it only needs names and membership.
 */
@Component
@RequiredArgsConstructor
public class CompetitionScopePersistenceAdapter implements CompetitionScopePort {

    private static final String COMPETES_IN = """
        FROM "user" u
        JOIN competitor c ON c.personal_data_id = u.personal_data_id
        JOIN competitor_competition cc ON cc.competitor_id = c.id
        WHERE u.id = :userId
        """;

    private final EntityManager entityManager;

    /** Deleted competitions (spec 0024) don't exist for access purposes: no scope reaches them. */
    @Override
    public Optional<String> findCompetitionName(@NonNull Integer competitionId) {
        List<?> names = entityManager.createNativeQuery("SELECT name FROM competition WHERE id = :id AND deleted_at IS NULL")
            .setParameter("id", competitionId)
            .getResultList();
        return names.stream().findFirst().map(name -> name == null ? "#" + competitionId : name.toString());
    }

    @Override
    public boolean isCompetitorIn(@NonNull Integer userId, @NonNull Integer competitionId) {
        return !entityManager.createNativeQuery("SELECT 1 " + COMPETES_IN + " AND cc.competition_id = :competitionId")
            .setParameter("userId", userId)
            .setParameter("competitionId", competitionId)
            .setMaxResults(1)
            .getResultList()
            .isEmpty();
    }

    @Override
    public Set<Integer> competitionsWhereCompetitor(@NonNull Integer userId) {
        Set<Integer> ids = new HashSet<>();
        for (Object id : entityManager.createNativeQuery("SELECT DISTINCT cc.competition_id " + COMPETES_IN)
            .setParameter("userId", userId)
            .getResultList()) {
            if (id != null) {
                ids.add(((Number) id).intValue());
            }
        }
        return ids;
    }
}
