package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import jakarta.persistence.EntityManager;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Reads user ids by username with a native query: PAM owns the {@code user} table (decisions/0002.*).
 */
@Component
@RequiredArgsConstructor
public class ScoringUserLookupPersistenceAdapter implements ScoringUserLookupPort {

    private final EntityManager entityManager;

    @Override
    public Optional<Integer> findUserId(@NonNull String username) {
        return entityManager.createNativeQuery("SELECT id FROM \"user\" WHERE username = :username")
            .setParameter("username", username)
            .getResultList().stream().findFirst().map(NativeValues::integer);
    }
}
