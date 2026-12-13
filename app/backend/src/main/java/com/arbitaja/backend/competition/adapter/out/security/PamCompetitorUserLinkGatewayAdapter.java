package com.arbitaja.backend.competition.adapter.out.security;

import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort;
import com.arbitaja.backend.pam.core.port.in.user.CompetitorUserLinkUseCase;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Reaches PAM's {@link CompetitorUserLinkUseCase} for the competitor-user link (spec 0034).
 */
@Component
@RequiredArgsConstructor
public class PamCompetitorUserLinkGatewayAdapter implements CompetitorUserLinkGatewayPort {

    private final CompetitorUserLinkUseCase pam;

    @Override
    public Optional<UserIdentity> findUser(@NonNull Integer userId) {
        return pam.findUser(userId).map(PamCompetitorUserLinkGatewayAdapter::toIdentity);
    }

    @Override
    public List<UserIdentity> findPossibleUsers(String email, String fullName) {
        return pam.findPossibleUsers(email, fullName).stream().map(PamCompetitorUserLinkGatewayAdapter::toIdentity).toList();
    }

    @Override
    public Optional<String> refusalToLink(@NonNull UserIdentity user) {
        return pam.refusalToLink(toPam(user));
    }

    @Override
    public void recordLink(@NonNull UserIdentity user, @NonNull Integer competitorId, String competitorAlias) {
        pam.recordLink(toPam(user), competitorId, competitorAlias);
    }

    @Override
    public void recordUnlink(@NonNull UserIdentity user, @NonNull Integer competitorId, String competitorAlias) {
        pam.recordUnlink(toPam(user), competitorId, competitorAlias);
    }

    private static UserIdentity toIdentity(CompetitorUserLinkUseCase.LinkedUser user) {
        return new UserIdentity(user.userId(), user.username(), user.fullName(), user.email(), user.schoolId());
    }

    private static CompetitorUserLinkUseCase.LinkedUser toPam(UserIdentity user) {
        return new CompetitorUserLinkUseCase.LinkedUser(user.userId(), user.username(), user.fullName(), user.email(),
            user.schoolId());
    }
}
