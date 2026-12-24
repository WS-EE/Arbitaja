package com.arbitaja.backend.pam.core.port.out.role;

import com.arbitaja.backend.pam.core.domain.model.RoleRef;
import lombok.NonNull;

import java.util.List;
import java.util.Set;

/** The role hierarchy (role_hierarchy): the senior role inherits the junior role. */
public interface RoleHierarchyRepositoryPort {

    /** Serialize hierarchy and dynamic set edits until the transaction ends. Take the lock before validation. */
    void lockForEdit();

    /** The roles the role inherits directly, by name. */
    List<RoleRef> findJuniors(@NonNull Integer roleId);

    /** The roles that inherit the role directly, by name. */
    List<RoleRef> findSeniors(@NonNull Integer roleId);

    /** Every role below the role (juniors, their juniors, …), without the role itself. */
    Set<Integer> findAllBelow(@NonNull Integer roleId);

    /** Every role above the role (seniors, their seniors, …), without the role itself. */
    Set<Integer> findAllAbove(@NonNull Integer roleId);

    void add(@NonNull Integer seniorRoleId, @NonNull Integer juniorRoleId);

    void remove(@NonNull Integer seniorRoleId, @NonNull Integer juniorRoleId);
}
