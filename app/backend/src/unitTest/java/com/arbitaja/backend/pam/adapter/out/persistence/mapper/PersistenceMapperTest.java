package com.arbitaja.backend.pam.adapter.out.persistence.mapper;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.PermissionJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.entity.PersonalDataJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.entity.RoleJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.entity.RolePermissionJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.entity.SchoolJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.entity.SignupUserJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.entity.UserJpaEntity;
import com.arbitaja.backend.pam.adapter.out.persistence.entity.UserRoleJpaEntity;
import com.arbitaja.backend.pam.core.domain.enums.RoleScope;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.SignupUser;
import com.arbitaja.backend.pam.core.domain.model.User;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersistenceMapperTest {

    private final PersistenceMapper mapper = new PersistenceMapper();

    @Test
    void toDomainUserMapsNestedDataAndRoles() {
        RoleJpaEntity roleEntity = RoleJpaEntity.builder().id(9).name("user").build();
        UserJpaEntity userEntity = UserJpaEntity.builder()
            .id(3)
            .username("alice")
            .saltedPassword("hash")
            .personalData(PersonalDataJpaEntity.builder()
                .id(4)
                .fullName("Alice")
                .email("alice@example.com")
                .school(SchoolJpaEntity.builder().id(2).name("School").build())
                .build())
            .build();
        userEntity.getUserRoles().add(UserRoleJpaEntity.builder().id(1).user(userEntity).role(roleEntity).build());

        User domain = mapper.toDomain(userEntity);

        assertEquals(3, domain.getId());
        assertEquals("alice", domain.getUsername());
        assertEquals("Alice", domain.getPersonalData().getFullName());
        assertEquals(1, domain.getUserRoles().size());
        assertEquals("user", domain.getUserRoles().iterator().next().getRole().getName());
    }

    @Test
    void toDomainRoleMapsSystemFlagScopeAndDirectPermissions() {
        PermissionJpaEntity viewUsers = PermissionJpaEntity.builder().id(1).name("View users").key("VIEW_USERS")
            .operation("view").objectType("user").build();
        RoleJpaEntity admin = RoleJpaEntity.builder().id(10).name("admin").description("Runs the system")
            .system(true).assignableScope("global").build();
        admin.getRolePermissions().add(RolePermissionJpaEntity.builder().id(100).role(admin).permission(viewUsers).build());

        Role mapped = mapper.toDomain(admin);

        assertEquals("admin", mapped.getName());
        assertEquals("Runs the system", mapped.getDescription());
        assertTrue(mapped.isSystem());
        assertEquals(RoleScope.GLOBAL, mapped.getAssignableScope());
        assertEquals(1, mapped.getRolePermissions().size());
        assertEquals("user", mapped.getRolePermissions().iterator().next().getPermission().getObjectType());
    }

    @Test
    void toEntityRoleWritesTheScopeAsItsDatabaseValue() {
        Role role = Role.builder().id(4).name("judge").assignableScope(RoleScope.COMPETITION).build();

        RoleJpaEntity entity = mapper.toEntity(role);

        assertEquals("competition", entity.getAssignableScope());
        assertFalse(entity.isSystem());
    }

    @Test
    void toEntityAndBackForSignupUserKeepsImportantFields() {
        SignupUser domain = SignupUser.builder()
            .id(22)
            .username("pending")
            .saltedPassword("hash")
            .isApproved(false)
            .createdAt(Instant.now())
            .personalData(com.arbitaja.backend.pam.core.domain.model.PersonalData.builder()
                .id(5)
                .fullName("Pending User")
                .email("pending@example.com")
                .school(com.arbitaja.backend.pam.core.domain.model.School.builder().id(1).name("School").build())
                .build())
            .build();

        SignupUserJpaEntity entity = mapper.toEntity(domain);
        SignupUser remapped = mapper.toDomain(entity);

        assertNotNull(entity.getPersonalData());
        assertEquals(22, remapped.getId());
        assertEquals("pending", remapped.getUsername());
        assertEquals("pending@example.com", remapped.getPersonalData().getEmail());
    }
}

