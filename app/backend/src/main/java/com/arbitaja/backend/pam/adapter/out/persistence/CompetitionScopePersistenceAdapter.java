package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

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

    /**
     * Who competes (spec 0034, decisions/0035.*): a competitor linked to the user, or an unlinked competitor whose
     * email in that competition is the user's (trimmed, case ignored). The second part fails closed, for links
     * nobody made yet.
     */
    private static final String COMPETES_IN = """
        FROM competition_competitor_person p
        WHERE (p.user_id = :userId
               OR (p.user_id IS NULL AND TRIM(p.email) <> ''
                   AND LOWER(TRIM(p.email)) = (SELECT LOWER(TRIM(pd.email)) FROM "user" u
                                               JOIN personal_data pd ON pd.id = u.personal_data_id
                                               WHERE u.id = :userId)))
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
        return !entityManager.createNativeQuery("SELECT 1 " + COMPETES_IN + " AND p.competition_id = :competitionId")
            .setParameter("userId", userId)
            .setParameter("competitionId", competitionId)
            .setMaxResults(1)
            .getResultList()
            .isEmpty();
    }

    @Override
    public Set<Integer> competitionsWhereCompetitor(@NonNull Integer userId) {
        Set<Integer> ids = new HashSet<>();
        for (Object id : entityManager.createNativeQuery("SELECT DISTINCT p.competition_id " + COMPETES_IN)
            .setParameter("userId", userId)
            .getResultList()) {
            if (id != null) {
                ids.add(NativeValues.integer(id));
            }
        }
        return ids;
    }
}
