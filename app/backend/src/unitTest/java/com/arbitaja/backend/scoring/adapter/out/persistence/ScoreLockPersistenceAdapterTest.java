package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort.ScoreKey;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Spec 0040: the keys of a batch are taken sorted, without repeats, in one statement. */
@ExtendWith(MockitoExtension.class)
class ScoreLockPersistenceAdapterTest {

    @Mock
    private EntityManager entityManager;
    @Mock
    private Query query;

    @InjectMocks
    private ScoreLockPersistenceAdapter adapter;

    @BeforeEach
    void setUp() {
        lenient().when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        lenient().when(query.setParameter(anyString(), any())).thenReturn(query);
    }

    @Test
    void theKeyIsPositiveAndDiffersForEachId() {
        long key = ScoreLockPersistenceAdapter.key(3, 7, 9);
        assertTrue(key > 0);
        assertNotEquals(key, ScoreLockPersistenceAdapter.key(3, 9, 7));
        assertNotEquals(key, ScoreLockPersistenceAdapter.key(4, 7, 9));
        assertTrue(ScoreLockPersistenceAdapter.key(2_097_151, 2_097_151, 2_097_151) > 0);
    }

    @Test
    void aPersonTakesOneKey() {
        adapter.lock(3, 7, 9);

        verify(query).setParameter("criterionId", 9);
        verify(query).setParameter("key", ScoreLockPersistenceAdapter.key(3, 7, 9));
        verify(query).getSingleResult();
    }

    @Test
    void aBatchTakesItsKeysSortedWithoutRepeatsInOneStatement() {
        long low = ScoreLockPersistenceAdapter.key(3, 1, 9);
        long high = ScoreLockPersistenceAdapter.key(3, 8, 2);

        adapter.lockAll(3, List.of(new ScoreKey(8, 2), new ScoreKey(1, 9), new ScoreKey(8, 2)));

        verify(entityManager, times(1)).createNativeQuery(anyString());
        verify(query).setParameter("criteria", "{2,9}");
        verify(query).setParameter("keys", "{" + low + "," + high + "}");
        verify(query).getResultList();
    }

    @Test
    void anEmptyBatchRunsNoStatement() {
        adapter.lockAll(3, List.of());

        verify(entityManager, never()).createNativeQuery(anyString());
    }
}
