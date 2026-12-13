package com.arbitaja.backend.pam.core.port.in.user;

import lombok.NonNull;

import java.util.List;
import java.util.Optional;

/**
 * For the competition module (spec 0034, decisions/0035.*): a competitor may be linked to a user, and linking is
 * checked like a change to that user's rights, because it switches on the conflict-of-interest rule for them.
 */
public interface CompetitorUserLinkUseCase {

    /** A user with their current name, email and school. */
    record LinkedUser(Integer userId, String username, String fullName, String email, Integer schoolId) {
    }

    Optional<LinkedUser> findUser(@NonNull Integer userId);

    /** Users whose email (trimmed, case ignored) or full name (trimmed, case ignored) matches, for a hint. */
    List<LinkedUser> findPossibleUsers(String email, String fullName);

    /**
     * Why the current actor may not link a competitor to the user, or unlink one: they need {@code ASSIGN_ROLES}
     * and every global permission the user holds. Empty when allowed.
     */
    Optional<String> refusalToLink(@NonNull LinkedUser user);

    /** Writes the {@code COMPETITOR_LINKED_TO_USER} audit event. */
    void recordLink(@NonNull LinkedUser user, @NonNull Integer competitorId, String competitorAlias);

    /** Writes the {@code COMPETITOR_UNLINKED_FROM_USER} audit event. */
    void recordUnlink(@NonNull LinkedUser user, @NonNull Integer competitorId, String competitorAlias);
}
