package com.arbitaja.backend.pam.core.application.access;

import com.arbitaja.backend.pam.core.application.permission.EffectivePermissions;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccessAdministrationRulesTest {

    @Mock
    private PermissionRepositoryPort permissionRepository;

    @Mock
    private EffectivePermissions effectivePermissions;

    @InjectMocks
    private AccessAdministrationRules rules;

    private static final CurrentActor.Actor MANAGER = new CurrentActor.Actor(2, "manager");

    @Test
    void outranksWhenHoldingEveryGlobalKeyOfTheTarget() {
        when(effectivePermissions.keysOf(2, null)).thenReturn(Set.of("MANAGE_USERS", "VIEW_COMPETITIONS"));
        when(effectivePermissions.keysOf(7, null)).thenReturn(Set.of("VIEW_COMPETITIONS"));

        assertDoesNotThrow(() -> rules.assertActorOutranks(MANAGER, 7, "bob", "change"));
    }

    @Test
    void refusesAndNamesTheMissingKeys() {
        when(effectivePermissions.keysOf(2, null)).thenReturn(Set.of("MANAGE_USERS"));
        when(effectivePermissions.keysOf(1, null)).thenReturn(Set.of("MANAGE_USERS", "MANAGE_ROLES", "ASSIGN_ROLES"));

        ForbiddenException ex = assertThrows(ForbiddenException.class,
            () -> rules.assertActorOutranks(MANAGER, 1, "admin", "reset the password of"));

        assertEquals("You can't reset the password of 'admin': they have permissions you don't hold "
            + "(ASSIGN_ROLES, MANAGE_ROLES)", ex.getMessage());
    }
}
