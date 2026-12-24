package com.arbitaja.backend.pam.core.application.sod;

import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.domain.enums.SodKind;
import com.arbitaja.backend.pam.core.domain.exception.SodException;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import com.arbitaja.backend.pam.core.domain.model.SodConstraint;
import com.arbitaja.backend.pam.core.port.in.sod.ManageSodConstraintsUseCase.SodCommand;
import com.arbitaja.backend.pam.core.port.out.role.RoleHierarchyRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.sod.SodConstraintRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ManageSodConstraintsServiceTest {

    @Mock
    private SodConstraintRepositoryPort constraints;
    @Mock
    private RoleRepositoryPort roleRepository;
    @Mock
    private RoleHierarchyRepositoryPort hierarchyRepository;
    @Mock
    private SeparationOfDuties separationOfDuties;
    @Mock
    private AuditTrail auditTrail;

    private ManageSodConstraintsService service;

    @BeforeEach
    void setUp() {
        service = new ManageSodConstraintsService(constraints, roleRepository, hierarchyRepository, separationOfDuties, auditTrail);
        when(roleRepository.findById(1)).thenReturn(Optional.of(Role.builder().id(1).name("cashier").build()));
        when(roleRepository.findById(2)).thenReturn(Optional.of(Role.builder().id(2).name("auditor").build()));
        when(hierarchyRepository.findAllBelow(anyInt())).thenReturn(Set.of());
        when(separationOfDuties.usersBreaking(any())).thenReturn(Set.of());
    }

    @Test
    void createsAStaticSetAndAuditsIt() {
        when(constraints.save(eq(null), eq("money"), eq(SodKind.STATIC), eq(2), anySet())).thenReturn(5);
        when(constraints.findById(5)).thenReturn(Optional.of(new SodConstraint(5, "money", SodKind.STATIC, 2,
            List.of(new RoleRef(1, "cashier"), new RoleRef(2, "auditor")), null, null)));

        SodConstraint created = service.create(new SodCommand("money", SodKind.STATIC, 2, List.of(1, 2)));

        assertEquals(5, created.id());
        verify(auditTrail).record(any());
    }

    @Test
    void refusesACardinalityAboveTheNumberOfRoles() {
        SodException e = assertThrows(SodException.class,
            () -> service.create(new SodCommand("money", SodKind.STATIC, 3, List.of(1, 2))));
        assertEquals(HttpStatus.BAD_REQUEST, e.getStatus());
    }

    @Test
    void refusesADynamicSetWithASeniorAndItsJunior() {
        when(hierarchyRepository.findAllBelow(1)).thenReturn(Set.of(2));

        SodException e = assertThrows(SodException.class,
            () -> service.create(new SodCommand("money", SodKind.DYNAMIC, 2, List.of(1, 2))));
        assertEquals(HttpStatus.BAD_REQUEST, e.getStatus());
        var edits = inOrder(hierarchyRepository);
        edits.verify(hierarchyRepository).lockForEdit();
        edits.verify(hierarchyRepository).findAllBelow(1);
    }

    @Test
    void refusesAStaticSetThatUsersAlreadyBreak() {
        when(separationOfDuties.usersBreaking(any())).thenReturn(Set.of("dana"));

        SodException e = assertThrows(SodException.class,
            () -> service.create(new SodCommand("money", SodKind.STATIC, 2, List.of(1, 2))));
        assertEquals(HttpStatus.CONFLICT, e.getStatus());
        verify(constraints, never()).save(any(), anyString(), any(), anyInt(), anySet());
    }
}
