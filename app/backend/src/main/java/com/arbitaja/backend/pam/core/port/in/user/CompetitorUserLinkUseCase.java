package com.arbitaja.backend.pam.core.port.in.user;

import lombok.NonNull;

import java.util.Optional;

/**
 * For the competition module (spec 0020): a competitor and a user are the same person when they
 * share a personal data row. Users are found by email so that a competitor can't be entered as a
 * separate person by accident, and linking one is checked like a change to that user's rights,
 * because it switches on the conflict-of-interest rule for them.
 */
public interface CompetitorUserLinkUseCase {

    record LinkedUser(Integer userId, String username, Integer personalDataId) {
    }

    /** A user whose personal data has this email (case ignored); the oldest if several do. */
    Optional<LinkedUser> findUserByEmail(@NonNull String email);

    /** The user who owns this personal data row, if any. */
    Optional<LinkedUser> findUserByPersonalData(@NonNull Integer personalDataId);

    /**
     * Why the current actor may not link a competitor to the user: they need {@code ASSIGN_ROLES}
     * and every global permission the user holds. Empty when allowed.
     */
    Optional<String> refusalToLink(@NonNull LinkedUser user);

    /**
     * Why the current actor may not change the user's name, email or school through a competitor:
     * they need {@code MANAGE_USERS} and every global permission the user holds. Empty when allowed.
     */
    Optional<String> refusalToEditPersonalData(@NonNull LinkedUser user);

    /** Writes the {@code COMPETITOR_LINKED_TO_USER} audit event. */
    void recordLink(@NonNull LinkedUser user, @NonNull Integer competitorId, String competitorAlias);
}
