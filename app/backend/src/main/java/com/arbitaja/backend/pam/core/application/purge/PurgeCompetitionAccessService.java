package com.arbitaja.backend.pam.core.application.purge;

import com.arbitaja.backend.pam.core.port.in.purge.PurgeCompetitionAccessUseCase;
import com.arbitaja.backend.pam.core.port.out.purge.AccessPurgeRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;

/**
 * PAM's part of the purge (spec 0024), also used to delete a competition without scores (spec 0041). Not an
 * administrative function of a person, so it writes no audit event of its own: the purge records a
 * {@code DELETED_DATA_PURGED} for each competition.
 */
@Service
@RequiredArgsConstructor
public class PurgeCompetitionAccessService implements PurgeCompetitionAccessUseCase {

    private final AccessPurgeRepositoryPort purgeRepository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void purgeCompetition(@NonNull Integer competitionId, @NonNull Collection<Integer> scriptUserIds) {
        purgeRepository.deleteRoleAssignmentsAndKeysIn(competitionId);
        if (!scriptUserIds.isEmpty()) {
            purgeRepository.deleteScriptUsers(scriptUserIds);
        }
    }
}
