package com.arbitaja.backend.competition.core.application.competition;

import com.arbitaja.backend.competition.core.port.out.scoring.BuiltinAgentGatewayPort;
import com.arbitaja.backend.competition.core.domain.enums.CompetitionAuditAction;
import com.arbitaja.backend.competition.core.domain.enums.CompetitionPermissionCode;
import com.arbitaja.backend.competition.core.domain.exception.DuplicateEntityException;
import com.arbitaja.backend.competition.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.competition.core.domain.exception.StateConflictException;
import com.arbitaja.backend.competition.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.competition.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.CompetitionCompetitor;
import com.arbitaja.backend.competition.core.domain.model.CompetitionOrganizer;
import com.arbitaja.backend.competition.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.competition.core.port.in.competition.ManageCompetitionUseCase;
import com.arbitaja.backend.competition.core.port.out.audit.CompetitionAuditPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionCompetitorQueryPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionMembershipPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionOrganizerLookupPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.purge.AccessDataPurgePort;
import com.arbitaja.backend.competition.core.port.out.purge.ScoringDataPurgePort;
import com.arbitaja.backend.competition.core.port.out.security.CompetitionPermissionGatewayPort;
import java.util.Objects;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Application service for competition write operations. An archived competition is read-only and a
 * deleted one is hidden (spec 0024). Lock the row before checking either condition, including for
 * lifecycle transitions, so a concurrent edit cannot overwrite a committed archive or deletion.
 */
@Service
@RequiredArgsConstructor
public class ManageCompetitionService implements ManageCompetitionUseCase {

    private final CompetitionRepositoryPort competitionRepository;
    private final CompetitionOrganizerLookupPort organizerLookup;
    private final CompetitionMembershipPort competitionMembership;
    private final CompetitionCompetitorQueryPort competitionCompetitorQuery;
    private final CompetitionPermissionGatewayPort permissionGateway;
    private final CompetitionAuditPort audit;
    private final ScoringDataPurgePort scoringPurge;
    private final AccessDataPurgePort accessPurge;
    private final DeletedDataRetention retention;
    private final BuiltinAgentGatewayPort builtinAgent;
    private final Clock clock;

    @Override
    @Transactional
    public Competition createCompetition(@NonNull UpsertCompetitionCommand command) {
        assertNameFree(command.getName(), null);

        Competition competition = toDomain(null, command);
        competition.validateTimes();
        Competition saved = competitionRepository.save(competition);
        builtinAgent.ensureFor(saved.getId());
        return saved;
    }

    @Override
    @Transactional
    public Competition updateCompetition(@NonNull Integer id, @NonNull UpsertCompetitionCommand command) {
        changeable(id);
        assertNameFree(command.getName(), id);

        Competition competition = toDomain(id, command);
        competition.validateTimes();
        return competitionRepository.save(competition);
    }

    @Override
    @Transactional
    public Competition addCompetitorToCompetition(@NonNull Integer competitionId, @NonNull Integer competitorId) {
        changeable(competitionId);
        if (!competitionMembership.existsCompetitor(competitorId)) {
            throw EntityNotFoundException.competitor(competitorId);
        }
        if (competitionMembership.isCompetitorInCompetition(competitionId, competitorId)) {
            throw DuplicateEntityException.competitorAlreadyInCompetition(competitionId, competitorId);
        }

        competitionMembership.addCompetitorToCompetition(competitionId, competitorId);
        return fetchCompetitionWithCompetitors(competitionId);
    }

    @Override
    @Transactional
    public Competition removeCompetitorFromCompetition(@NonNull Integer competitionId, @NonNull Integer competitorId) {
        changeable(competitionId);
        if (!competitionMembership.existsCompetitor(competitorId)) {
            throw EntityNotFoundException.competitor(competitorId);
        }
        if (!competitionMembership.isCompetitorInCompetition(competitionId, competitorId)) {
            throw EntityNotFoundException.competitorInCompetition(competitionId, competitorId);
        }

        competitionMembership.removeCompetitorFromCompetition(competitionId, competitorId);
        return fetchCompetitionWithCompetitors(competitionId);
    }

    @Override
    @Transactional
    public Competition overwriteCompetitionCompetitors(@NonNull Integer competitionId, List<Integer> competitorIds) {
        changeable(competitionId);

        Set<Integer> requestedCompetitorIds = competitorIds == null
            ? Set.of()
            : new LinkedHashSet<>(competitorIds);

        requestedCompetitorIds.forEach(competitorId -> {
            if (!competitionMembership.existsCompetitor(competitorId)) {
                throw EntityNotFoundException.competitor(competitorId);
            }
        });

        Set<Integer> currentCompetitorIds = competitionCompetitorQuery.findByCompetitionId(competitionId).stream()
            .map(CompetitionCompetitor::getId)
            .filter(Objects::nonNull)
            .collect(java.util.stream.Collectors.toSet());

        currentCompetitorIds.stream()
            .filter(currentId -> !requestedCompetitorIds.contains(currentId))
            .forEach(competitorId -> competitionMembership.removeCompetitorFromCompetition(competitionId, competitorId));

        requestedCompetitorIds.stream()
            .filter(requestedId -> !currentCompetitorIds.contains(requestedId))
            .forEach(competitorId -> competitionMembership.addCompetitorToCompetition(competitionId, competitorId));

        return fetchCompetitionWithCompetitors(competitionId);
    }

    @Override
    @Transactional
    public void deleteCompetition(@NonNull Integer id, String competitionName, @NonNull String actorUsername) {
        Competition competition = loadForUpdate(id);
        long scores = competitionRepository.countScores(id);
        if (scores > 0) {
            softDelete(competition, scores, competitionName, actorUsername);
            return;
        }
        long assignments = competitionRepository.countRoleAssignments(id);
        if (assignments > 0) {
            throw EntityInUseException.competitionHasRoleAssignments(competition.getName(), assignments);
        }
        long activeKeys = competitionRepository.countActiveApiKeys(id);
        if (activeKeys > 0) {
            throw EntityInUseException.competitionHasActiveApiKeys(competition.getName(), activeKeys);
        }
        removeWithoutScores(competition);
    }

    /**
     * Removes a competition without scores (deleted rows included) through the purge's own ports (spec 0041), so
     * it removes exactly what the purge would: holds, checks, agents, scripts, target hosts and criterion links,
     * then the dead keys and agent accounts, then the memberships and the row. The checks above leave no scores,
     * role assignments or active keys for it to remove; a score recorded since the count rolls the delete back,
     * because scores are never deleted with something else (decisions/0024.*).
     */
    private void removeWithoutScores(Competition competition) {
        Integer id = competition.getId();
        ScoringDataPurgePort.PurgedScoring scoring = scoringPurge.purgeCompetition(id);
        if (scoring.scores() > 0) {
            throw StateConflictException.scoresNotArchived(competition.getName());
        }
        accessPurge.purgeCompetition(id, scoring.agentUserIds());
        competitionRepository.purge(id);
    }

    /**
     * A competition with scores is only marked deleted, with everything left in place until the purge
     * (spec 0024, decisions/0027.*): it must be archived, and the actor needs the global DELETE_SCORING_RESULTS.
     */
    private void softDelete(Competition competition, long scores, String competitionName, String actorUsername) {
        if (!competition.isArchived()) {
            throw StateConflictException.scoresNotArchived(competition.getName());
        }
        if (!permissionGateway.userHasPermissions(actorUsername,
            new CompetitionPermissionCode[]{CompetitionPermissionCode.DELETE_SCORING_RESULTS}, null)) {
            throw new ForbiddenException("Deleting a competition with scores needs the DELETE_SCORING_RESULTS permission");
        }
        if (!competition.getName().equals(competitionName)) {
            throw new StateConflictException("Type the current competition name to confirm deletion.");
        }
        Instant now = Instant.now(clock);
        competitionRepository.markDeleted(competition.getId(), actorId(actorUsername), now);
        Map<String, Object> details = details(competition);
        details.put("score_count", scores);
        details.put("purge_date", retention.purgeDateOf(now).toString());
        audit.record(CompetitionAuditAction.COMPETITION_DELETED, competition.getId(), details);
    }

    @Override
    @Transactional
    public Competition archiveCompetition(@NonNull Integer id, @NonNull String actorUsername) {
        Competition competition = loadForUpdate(id);
        Instant now = Instant.now(clock);
        competition.assertCanArchive(now);
        competitionRepository.markArchived(id, actorId(actorUsername), now);
        audit.record(CompetitionAuditAction.COMPETITION_ARCHIVED, id, details(competition));
        return fetchCompetitionWithCompetitors(id);
    }

    @Override
    @Transactional
    public Competition unarchiveCompetition(@NonNull Integer id) {
        Competition competition = loadForUpdate(id);
        if (!competition.isArchived()) {
            throw StateConflictException.notArchived(competition.getName());
        }
        competitionRepository.clearArchived(id);
        audit.record(CompetitionAuditAction.COMPETITION_UNARCHIVED, id, details(competition));
        return fetchCompetitionWithCompetitors(id);
    }

    @Override
    @Transactional
    public Competition restoreCompetition(@NonNull Integer id) {
        Competition competition = competitionRepository.findDeletedForUpdate(id)
            .orElseThrow(() -> EntityNotFoundException.competition(id));
        competitionRepository.clearDeleted(id);
        audit.record(CompetitionAuditAction.COMPETITION_RESTORED, id, details(competition));
        return fetchCompetitionWithCompetitors(id);
    }

    /** The competition exists, isn't deleted and isn't archived. */
    private Competition changeable(Integer id) {
        Competition competition = loadForUpdate(id);
        competition.assertNotArchived();
        return competition;
    }

    /** No other live competition has the name, and no deleted one holds it until the purge. */
    private void assertNameFree(String name, Integer ownId) {
        boolean taken = ownId == null
            ? competitionRepository.existsByName(name)
            : competitionRepository.existsByNameAndIdNot(name, ownId);
        if (taken) {
            throw DuplicateEntityException.competitionByName(name);
        }
        competitionRepository.findDeletionOfName(name).ifPresent(deletedAt -> {
            throw DuplicateEntityException.competitionNameHeldByDeleted(name, retention.purgeDateOf(deletedAt));
        });
    }

    private Integer actorId(String username) {
        return organizerLookup.findByUsername(username).map(CompetitionOrganizer::getId).orElse(null);
    }

    private static Map<String, Object> details(Competition competition) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        return details;
    }

    private Competition fetchCompetitionWithCompetitors(Integer competitionId) {
        Competition competition = competitionRepository.findById(competitionId)
            .orElseThrow(() -> EntityNotFoundException.competition(competitionId));
        competition.setCompetitors(competitionCompetitorQuery.findByCompetitionId(competitionId));
        return competition;
    }

    private Competition toDomain(Integer id, UpsertCompetitionCommand command) {
        CompetitionOrganizer organizer = resolveOrganizer(command);

        return Competition.builder()
            .id(id)
            .name(command.getName())
            .startTime(command.getStartTime())
            .endTime(command.getEndTime())
            .scoreShowtime(command.getScoreShowtime())
            .publishScores(command.getPublishScores())
            .organizer(organizer)
            .build();
    }

    private CompetitionOrganizer resolveOrganizer(UpsertCompetitionCommand command) {
        if (command.getOrganizerId() != null) {
            return organizerLookup.findById(command.getOrganizerId())
                .orElseThrow(() -> EntityNotFoundException.organizer(command.getOrganizerId()));
        }

        throw new IllegalArgumentException("OrganizerId must be provided");
    }

    /** The competition, or 404; deleted competitions aren't found. */
    private Competition loadForUpdate(Integer id) {
        return competitionRepository.findForUpdate(id).orElseThrow(() -> EntityNotFoundException.competition(id));
    }
}
