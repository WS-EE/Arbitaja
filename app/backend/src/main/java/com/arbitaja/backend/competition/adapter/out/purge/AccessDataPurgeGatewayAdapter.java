package com.arbitaja.backend.competition.adapter.out.purge;

import com.arbitaja.backend.competition.core.port.out.purge.AccessDataPurgePort;
import com.arbitaja.backend.pam.core.port.in.purge.PurgeCompetitionAccessUseCase;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;

/**
 * Calls PAM's purge in-port (spec 0024).
 */
@Component
@RequiredArgsConstructor
public class AccessDataPurgeGatewayAdapter implements AccessDataPurgePort {

    private final PurgeCompetitionAccessUseCase accessPurge;

    @Override
    public void purgeCompetition(@NonNull Integer competitionId, @NonNull Collection<Integer> scriptUserIds) {
        accessPurge.purgeCompetition(competitionId, scriptUserIds);
    }
}
