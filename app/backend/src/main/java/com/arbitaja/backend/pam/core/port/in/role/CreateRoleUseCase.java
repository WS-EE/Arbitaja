package com.arbitaja.backend.pam.core.port.in.role;

import com.arbitaja.backend.pam.core.domain.model.Role;
import jakarta.transaction.Transactional;

import com.arbitaja.backend.pam.core.domain.enums.RoleScope;

import java.util.List;

/**
 * Input port for role creation and update operations.
 */
public interface CreateRoleUseCase {

    /**
     * Create a new role
     *
     * @param command Role creation command
     * @return Created role
     */
    @Transactional
    Role createRole(RoleCommand command);

    /**
     * Update an existing role
     *
     * @param id      Role ID
     * @param command Role update command
     * @return Updated role
     */
    @Transactional
    Role updateRole(Integer id, RoleCommand command);

    @Transactional
    void deleteRole(Integer id);

    /**
     * @param assignableScope where the role may be assigned; {@code null} keeps the current scope
     *                        (or {@code global} for a new role)
     */
    record RoleCommand(
        String name,
        String description,
        List<Integer> permissionIds,
        RoleScope assignableScope
    ) {

        public RoleCommand(String name, String description, List<Integer> permissionIds) {
            this(name, description, permissionIds, null);
        }
    }
}
