package com.arbitaja.backend.competition.core.port.out.security;

import lombok.NonNull;

import java.util.List;
import java.util.Optional;

/**
 * Asks PAM about the user a competitor is linked to (spec 0034, decisions/0035.*). Linking is checked like a change
 * to that user's rights, because it switches on the conflict-of-interest rule for them.
 */
public interface CompetitorUserLinkGatewayPort {

    /** A user and their current name, email and school. */
    record UserIdentity(Integer userId, String username, String fullName, String email, Integer schoolId) {
    }

    Optional<UserIdentity> findUser(@NonNull Integer userId);

    /** Users with this email (trimmed, case ignored) or this full name, for the "Possible user" hint. */
    List<UserIdentity> findPossibleUsers(String email, String fullName);

    /** Empty when the current actor may link a competitor to the user (or unlink it), else the reason they may not. */
    Optional<String> refusalToLink(@NonNull UserIdentity user);

    void recordLink(@NonNull UserIdentity user, @NonNull Integer competitorId, String competitorAlias);

    void recordUnlink(@NonNull UserIdentity user, @NonNull Integer competitorId, String competitorAlias);
}
