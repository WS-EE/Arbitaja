package com.arbitaja.backend.pam.core.port.out.purge;

import lombok.NonNull;

import java.util.Collection;

/**
 * Removes a purged competition's access rows (spec 0024).
 */
public interface AccessPurgeRepositoryPort {

    void deleteRoleAssignmentsAndKeysIn(@NonNull Integer competitionId);

    void deleteScriptUsers(@NonNull Collection<Integer> userIds);
}
