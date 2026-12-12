package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.pam.adapter.out.persistence.mapper.PersistenceMapper;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.PermissionJpaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PermissionPersistenceAdapterTest {

    @Mock
    private PermissionJpaRepository permissionJpaRepository;

    @Mock
    private PersistenceMapper mapper;

    @InjectMocks
    private PermissionPersistenceAdapter adapter;

    @Mock
    private EffectivePermissionsRequestCache requestCache;

    @SuppressWarnings("unchecked")
    @Test
    void findEffectivePermissionKeysLoadsThroughTheRequestCache() {
        when(permissionJpaRepository.findEffectivePermissionKeys(5, null)).thenReturn(List.of("VIEW_USERS", "VIEW_ROLES"));
        when(requestCache.get(eq(5), isNull(), any())).thenAnswer(inv -> ((Supplier<Set<String>>) inv.getArgument(2)).get());

        assertEquals(Set.of("VIEW_USERS", "VIEW_ROLES"), adapter.findEffectivePermissionKeys(5, null));
    }
}

