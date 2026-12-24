package com.arbitaja.backend.competition.core.application.purge;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionAuditAction;
import com.arbitaja.backend.competition.core.port.out.audit.CompetitionAuditPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.competitor.CompetitorRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.purge.AccessDataPurgePort;
import com.arbitaja.backend.competition.core.port.out.purge.ScoringDataPurgePort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The purge's steps, each in its own transaction (spec 0041): a step that fails rolls back only itself, so one
 * competition the purge can't remove doesn't keep the others. A separate bean from
 * {@link PurgeDeletedDataService}, because a self-call wouldn't start a new transaction.
 */
@Service
@RequiredArgsConstructor
public class PurgeDeletedDataSteps {

    /** What purging one competition removed, and what may now be unused. */
    public record PurgedCompetition(String name, long scores, List<Integer> competitorIds, List<Integer> criterionIds) {
    }

    /** What the last step removed. */
    public record PurgedLeftovers(long competitors, long criteria, long deletedScoreRows) {

        boolean isEmpty() {
            return competitors == 0 && criteria == 0 && deletedScoreRows == 0;
        }
    }

    private final CompetitionRepositoryPort competitionRepository;
    private final CompetitorRepositoryPort competitorRepository;
    private final ScoringDataPurgePort scoringPurge;
    private final AccessDataPurgePort accessPurge;
    private final CompetitionAuditPort audit;

    /**
     * Removes a deleted competition in foreign-key order: scoring first (scores, agents, checks, holds, criterion
     * links), then PAM (role assignments, keys, agents' accounts), then the competition and its memberships. Its
     * own {@code DELETED_DATA_PURGED} event commits with it.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<PurgedCompetition> purgeCompetition(@NonNull Integer competitionId, @NonNull Instant cutoff,
                                                         int retentionDays) {
        // The candidate scan ran in a different transaction. A restore (even followed by a fresh
        // deletion) cancels this purge. Lock and recheck before removing any scoring or access data.
        Optional<String> due = competitionRepository.lockDeletedForPurge(competitionId, cutoff);
        if (due.isEmpty()) {
            return Optional.empty();
        }
        String name = due.orElseThrow();
        ScoringDataPurgePort.PurgedScoring scoring = scoringPurge.purgeCompetition(competitionId);
        accessPurge.purgeCompetition(competitionId, scoring.agentUserIds());
        List<Integer> competitors = competitionRepository.purge(competitionId);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_names", List.of(name));
        details.put("competition_id", competitionId);
        details.put("score_count", scoring.scores());
        details.put("retention_days", retentionDays);
        audit.record(CompetitionAuditAction.DELETED_DATA_PURGED, null, details);
        return Optional.of(new PurgedCompetition(name, scoring.scores(), competitors, scoring.criterionIds()));
    }

    /**
     * Removes the given competitors and criteria that nothing uses any more, and the deleted score rows of live
     * competitions deleted before the cutoff; one {@code DELETED_DATA_PURGED} event when anything went.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PurgedLeftovers purgeLeftovers(@NonNull Collection<Integer> competitorIds,
                                          @NonNull Collection<Integer> criterionIds,
                                          @NonNull Instant cutoff, int retentionDays) {
        long competitors = competitorIds.isEmpty() ? 0 : competitorRepository.purgeUnused(competitorIds);
        long criteria = scoringPurge.purgeUnusedCriteria(criterionIds);
        long deletedRows = scoringPurge.purgeDeletedScoresBefore(cutoff);
        PurgedLeftovers leftovers = new PurgedLeftovers(competitors, criteria, deletedRows);
        if (!leftovers.isEmpty()) {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("competitor_count", competitors);
            details.put("criterion_count", criteria);
            details.put("deleted_score_row_count", deletedRows);
            details.put("retention_days", retentionDays);
            audit.record(CompetitionAuditAction.DELETED_DATA_PURGED, null, details);
        }
        return leftovers;
    }
}
