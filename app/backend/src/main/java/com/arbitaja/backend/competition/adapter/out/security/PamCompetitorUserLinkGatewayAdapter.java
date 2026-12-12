package com.arbitaja.backend.competition.adapter.out.security;

import com.arbitaja.backend.competition.core.port.out.security.CompetitorUserLinkGatewayPort;
import com.arbitaja.backend.pam.core.port.in.user.CompetitorUserLinkUseCase;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class PamCompetitorUserLinkGatewayAdapter implements CompetitorUserLinkGatewayPort {

    private final CompetitorUserLinkUseCase pam;

    @Override
    public Optional<UserIdentity> findUserByEmail(@NonNull String email) {
        return pam.findUserByEmail(email).map(PamCompetitorUserLinkGatewayAdapter::toIdentity);
    }

    @Override
    public Optional<UserIdentity> findUserByPersonalData(@NonNull Integer personalDataId) {
        return pam.findUserByPersonalData(personalDataId).map(PamCompetitorUserLinkGatewayAdapter::toIdentity);
    }

    @Override
    public Optional<String> refusalToLink(@NonNull UserIdentity user) {
        return pam.refusalToLink(toPam(user));
    }

    @Override
    public Optional<String> refusalToEditPersonalData(@NonNull UserIdentity user) {
        return pam.refusalToEditPersonalData(toPam(user));
    }

    @Override
    public void recordLink(@NonNull UserIdentity user, @NonNull Integer competitorId, String competitorAlias) {
        pam.recordLink(toPam(user), competitorId, competitorAlias);
    }

    private static UserIdentity toIdentity(CompetitorUserLinkUseCase.LinkedUser user) {
        return new UserIdentity(user.userId(), user.username(), user.personalDataId());
    }

    private static CompetitorUserLinkUseCase.LinkedUser toPam(UserIdentity user) {
        return new CompetitorUserLinkUseCase.LinkedUser(user.userId(), user.username(), user.personalDataId());
    }
}
