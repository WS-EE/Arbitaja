package com.arbitaja.backend.competition.core.port.out.security;

import lombok.NonNull;

import java.util.Optional;

/**
 * Asks PAM about the user a competitor may be (spec 0020). A competitor and a user are the same
 * person when they share a personal data row; the user's email is the guard against entering them
 * twice.
 */
public interface CompetitorUserLinkGatewayPort {

    record UserIdentity(Integer userId, String username, Integer personalDataId) {
    }

    Optional<UserIdentity> findUserByEmail(@NonNull String email);

    Optional<UserIdentity> findUserByPersonalData(@NonNull Integer personalDataId);

    /** Empty when the current actor may link a competitor to the user, else the reason they may not. */
    Optional<String> refusalToLink(@NonNull UserIdentity user);

    /** Empty when the current actor may change the user's name, email or school, else the reason. */
    Optional<String> refusalToEditPersonalData(@NonNull UserIdentity user);

    void recordLink(@NonNull UserIdentity user, @NonNull Integer competitorId, String competitorAlias);
}
