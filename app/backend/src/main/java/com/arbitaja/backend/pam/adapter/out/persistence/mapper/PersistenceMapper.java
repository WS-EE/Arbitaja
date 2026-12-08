package com.arbitaja.backend.pam.adapter.out.persistence.mapper;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.*;
import com.arbitaja.backend.pam.core.domain.enums.RoleScope;
import com.arbitaja.backend.pam.core.domain.model.*;
import lombok.NonNull;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.stream.Collectors;

/**
 * Mapper for converting between domain models and JPA entities.
 */
@Component
public class PersistenceMapper {

    // User mappings
    public User toDomain(@NonNull UserJpaEntity entity) {
        User user = User.builder()
            .id(entity.getId())
            .username(entity.getUsername())
            .saltedPassword(entity.getSaltedPassword())
            .loginEnabled(entity.isLoginEnabled())
            .personalData(entity.getPersonalData() != null ? toDomain(entity.getPersonalData()) : null)
            .build();

        if (entity.getUserRoles() != null && !entity.getUserRoles().isEmpty()) {
            user.setUserRoles(entity.getUserRoles().stream()
                .map(ur -> toDomainUserRole(ur, user))
                .collect(Collectors.toSet()));
        }

        return user;
    }

    public UserJpaEntity toEntity(@NonNull User domain) {
        UserJpaEntity userEntity = UserJpaEntity.builder()
            .id(domain.getId())
            .username(domain.getUsername())
            .saltedPassword(domain.getSaltedPassword())
            .loginEnabled(domain.isLoginEnabled())
            .personalData(domain.getPersonalData() != null ? toEntity(domain.getPersonalData()) : null)
            .build();
        // userRoles stay empty: the entity's collection is read-only (UserJpaEntity.userRoles).
        return userEntity;
    }

    // PersonalData mappings
    public PersonalData toDomain(@NonNull PersonalDataJpaEntity entity) {
        return PersonalData.builder()
            .id(entity.getId())
            .fullName(entity.getFullName())
            .email(entity.getEmail())
            .school(entity.getSchool() != null ? toDomain(entity.getSchool()) : null)
            .createdAt(entity.getCreatedAt())
            .build();
    }

    public PersonalDataJpaEntity toEntity(@NonNull PersonalData domain) {
        return PersonalDataJpaEntity.builder()
            .id(domain.getId())
            .fullName(domain.getFullName())
            .email(domain.getEmail())
            .school(domain.getSchool() != null ? toEntity(domain.getSchool()) : null)
            .createdAt(domain.getCreatedAt())
            .build();
    }

    // School mappings
    public School toDomain(@NonNull SchoolJpaEntity entity) {
        return School.builder()
            .id(entity.getId())
            .name(entity.getName())
            .build();
    }

    public SchoolJpaEntity toEntity(@NonNull School domain) {
        return SchoolJpaEntity.builder()
            .id(domain.getId())
            .name(domain.getName())
            .build();
    }

    // Role mappings
    public Role toDomain(@NonNull RoleJpaEntity entity) {
        Role role = Role.builder()
            .id(entity.getId())
            .name(entity.getName())
            .description(entity.getDescription())
            .system(entity.isSystem())
            .assignableScope(RoleScope.fromDbValue(entity.getAssignableScope()))
            .createdAt(entity.getCreatedAt())
            .changedAt(entity.getChangedAt())
            .build();

        if (entity.getRolePermissions() != null) {
            role.setRolePermissions(entity.getRolePermissions().stream()
                .filter(rp -> rp.getPermission() != null)
                .map(rp -> RolePermission.builder()
                    .id(rp.getId())
                    .permission(toDomain(rp.getPermission()))
                    .role(role)
                    .build())
                .collect(Collectors.toCollection(LinkedHashSet::new)));
        }
        return role;
    }

    public RolePermission toDomain(@NonNull RolePermissionJpaEntity entity) {
        return RolePermission.builder()
            .id(entity.getId())
            .permission(toDomain(entity.getPermission()))
            .role(toDomain(entity.getRole()))
            .build();
    }

    public RolePermissionJpaEntity toEntity(@NonNull RolePermission domain) {
        return RolePermissionJpaEntity.builder()
            .id(domain.getId())
            .permission(toEntity(domain.getPermission()))
            .role(toEntity(domain.getRole()))
            .build();
    }

    public RoleJpaEntity toEntity(@NonNull Role domain) {
        return RoleJpaEntity.builder()
            .id(domain.getId())
            .name(domain.getName())
            .description(domain.getDescription())
            .system(domain.isSystem())
            .assignableScope((domain.getAssignableScope() == null ? RoleScope.GLOBAL : domain.getAssignableScope()).dbValue())
            .createdAt(domain.getCreatedAt())
            .changedAt(domain.getChangedAt())
            .build();
    }

    // Permission mappings
    public Permission toDomain(@NonNull PermissionJpaEntity entity) {
        return Permission.builder()
            .id(entity.getId())
            .name(entity.getName())
            .key(entity.getKey())
            .operation(entity.getOperation())
            .objectType(entity.getObjectType())
            .scopable(entity.isScopable())
            .description(entity.getDescription())
            .build();
    }

    public PermissionJpaEntity toEntity(@NonNull Permission domain) {
        return PermissionJpaEntity.builder()
            .id(domain.getId())
            .name(domain.getName())
            .key(domain.getKey())
            .operation(domain.getOperation())
            .objectType(domain.getObjectType())
            .scopable(domain.isScopable())
            .description(domain.getDescription())
            .build();
    }

    // UserRole mappings
    private UserRole toDomainUserRole(@NonNull UserRoleJpaEntity entity, User user) {
        return UserRole.builder()
            .id(entity.getId())
            .user(user)
            .role(toDomain(entity.getRole()))
            .createdAt(entity.getCreatedAt())
            .build();
    }

    // SignupUser mappings
    public SignupUser toDomain(@NonNull SignupUserJpaEntity entity) {
        return SignupUser.builder()
            .id(entity.getId())
            .username(entity.getUsername())
            .saltedPassword(entity.getSaltedPassword())
            .personalData(entity.getPersonalData() != null ? toDomain(entity.getPersonalData()) : null)
            .isApproved(entity.getIsApproved())
            .createdAt(entity.getCreatedAt())
            .build();
    }

    public SignupUserJpaEntity toEntity(@NonNull SignupUser domain) {
        return SignupUserJpaEntity.builder()
            .id(domain.getId())
            .username(domain.getUsername())
            .saltedPassword(domain.getSaltedPassword())
            .personalData(domain.getPersonalData() != null ? toEntity(domain.getPersonalData()) : null)
            .isApproved(domain.getIsApproved())
            .createdAt(domain.getCreatedAt())
            .build();
    }

    public UserRoleJpaEntity toEntity(@NonNull UserRole domain) {
        return UserRoleJpaEntity.builder()
            .id(domain.getId())
            .user(toEntity(domain.getUser()))
            .role(toEntity(domain.getRole()))
            .createdAt(domain.getCreatedAt())
            .build();
    }

    public UserRole toDomain(@NonNull UserRoleJpaEntity entity) {
        return UserRole.builder()
            .id(entity.getId())
            .user(toDomain(entity.getUser()))
            .role(toDomain(entity.getRole()))
            .createdAt(entity.getCreatedAt())
            .build();
    }
}
