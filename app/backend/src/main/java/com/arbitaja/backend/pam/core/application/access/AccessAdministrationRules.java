package com.arbitaja.backend.pam.core.application.access;

import com.arbitaja.backend.pam.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.application.permission.EffectivePermissions;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.ASSIGN_ROLES;
import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.MANAGE_ROLES;

/**
 * The rules every administrative function follows (spec 0005, "Administrative functions"):
 * no privilege escalation, no self-assignment and no lock-out.
 */
@Component
@RequiredArgsConstructor
public class AccessAdministrationRules {

    /** Someone must always keep these, or nobody could repair roles and assignments again. */
    public static final Set<String> LOCK_OUT_KEYS = Set.of(ASSIGN_ROLES.name(), MANAGE_ROLES.name());

    private final PermissionRepositoryPort permissionRepository;
    private final EffectivePermissions effectivePermissions;

    /**
     * No privilege escalation: the actor may only give permissions they hold themselves, globally.
     *
     * @param what what the actor tries to do, for the message ("assign role 'judge'")
     */
    public void assertActorHolds(CurrentActor.Actor actor, Collection<String> keys, String what) {
        assertActorHolds(actor, keys, what, null);
    }

    /**
     * No privilege escalation in a scope: for an assignment limited to a competition, the actor
     * must hold the keys in that competition (their global keys count there too).
     */
    public void assertActorHolds(CurrentActor.Actor actor, Collection<String> keys, String what, Integer competitionId) {
        Set<String> held = effectivePermissions.keysOf(actor.id(), competitionId);
        List<String> missing = keys.stream().filter(key -> !held.contains(key)).distinct().sorted().toList();
        if (!missing.isEmpty()) {
            throw ForbiddenException.escalation(what, missing);
        }
    }

    /**
     * No takeover (spec 0016): changing another user's password, username or login, or deleting
     * them, needs every global permission they hold, or the actor could log in as someone stronger.
     *
     * @param what what the actor tries to do, for the message ("reset the password of")
     */
    public void assertActorOutranks(CurrentActor.Actor actor, Integer targetUserId, String targetUsername, String what) {
        Set<String> held = effectivePermissions.keysOf(actor.id(), null);
        List<String> missing = effectivePermissions.keysOf(targetUserId, null).stream()
            .filter(key -> !held.contains(key)).distinct().sorted().toList();
        if (!missing.isEmpty()) {
            throw ForbiddenException.outranked(what, targetUsername, missing);
        }
    }

    /** Nobody gives themselves new assignments; removing your own is allowed. */
    public void assertNotSelf(CurrentActor.Actor actor, Integer targetUserId) {
        if (actor.id().equals(targetUserId)) {
            throw ForbiddenException.selfAssignment();
        }
    }

    /**
     * No lock-out: after the change, at least one user must still hold both ASSIGN_ROLES and
     * MANAGE_ROLES. Call it inside the change's transaction, so a refusal rolls the change back.
     */
    public void assertNotLockedOut() {
        if (permissionRepository.countUsersHoldingAll(LOCK_OUT_KEYS) == 0) {
            throw EntityInUseException.lockOut();
        }
    }
}
