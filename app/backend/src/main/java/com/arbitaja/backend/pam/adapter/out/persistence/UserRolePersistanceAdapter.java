package com.arbitaja.backend.pam.adapter.out.persistence;

import com.arbitaja.backend.pam.adapter.out.persistence.mapper.PersistenceMapper;
import com.arbitaja.backend.pam.adapter.out.persistence.projection.RoleAssignmentRow;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.UserRoleJpaRepository;
import com.arbitaja.backend.pam.core.domain.model.RoleAssignment;
import com.arbitaja.backend.pam.core.domain.model.UserRole;
import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class UserRolePersistanceAdapter implements UserRoleRepositoryPort {

    private final UserRoleJpaRepository userRoleJpaRepository;
    private final PersistenceMapper mapper;
    private final EffectivePermissionsRequestCache requestCache;
    private final CompetitionScopePort competitionScope;

    @Override
    public UserRole saveUserRole(UserRole userRole) {
        requestCache.clear();
        return mapper.toDomain(userRoleJpaRepository.save(mapper.toEntity(userRole)));
    }

    @Override
    public void assign(@NonNull Integer userId, @NonNull Integer roleId, Integer competitionId, Integer grantedByUserId) {
        requestCache.clear();
        userRoleJpaRepository.insertAssignment(userId, roleId, competitionId, grantedByUserId);
    }

    @Override
    public boolean hasGlobalAssignments(@NonNull Integer roleId) {
        return userRoleJpaRepository.existsGlobalAssignmentOfRole(roleId);
    }

    @Override
    public boolean hasCompetitionAssignments(@NonNull Integer roleId) {
        return userRoleJpaRepository.existsCompetitionAssignmentOfRole(roleId);
    }

    @Override
    public void deleteById(@NonNull Integer assignmentId) {
        requestCache.clear();
        userRoleJpaRepository.deleteAssignment(assignmentId);
    }

    @Override
    public List<RoleAssignment> findByUserId(@NonNull Integer userId) {
        return toDomain(userRoleJpaRepository.findAssignmentsOfUser(userId));
    }

    @Override
    public List<RoleAssignment> findByRoleId(@NonNull Integer roleId) {
        return toDomain(userRoleJpaRepository.findAssignmentsOfRole(roleId));
    }

    @Override
    public void clearGrantor(@NonNull Integer grantedByUserId) {
        userRoleJpaRepository.clearGrantor(grantedByUserId);
    }

    private List<RoleAssignment> toDomain(List<RoleAssignmentRow> rows) {
        Map<Integer, String> competitionNames = new HashMap<>();
        return rows.stream().map(row -> new RoleAssignment(row.id(), row.userId(), row.username(), row.roleId(),
            row.roleName(), row.grantedByUserId(), row.grantedByUsername(),
            row.createdAt() == null ? null : row.createdAt().toInstant(),
            row.competitionId(),
            row.competitionId() == null ? null : competitionNames.computeIfAbsent(row.competitionId(),
                id -> competitionScope.findCompetitionName(id).orElse("#" + id))))
            .toList();
    }
}
