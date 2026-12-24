package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.application.check.PersonScoreHolds;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.model.DeletedScores;
import com.arbitaja.backend.scoring.core.domain.model.HistoryFilter;
import com.arbitaja.backend.scoring.core.domain.model.Reason;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.in.history.ManageScoringHistoryUseCase;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreLockPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryArchivePort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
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
import java.util.UUID;

/**
 * Corrections, deletes and restores of recorded scores (spec 0024, decisions/0024.*).
 *
 * <ul>
 *     <li>A correction never changes a row: it adds one with the same score time and {@code replaces_id}.</li>
 *     <li>Deletes move rows with their whole correction chain to the archive table, inside one competition,
 *     until the purge; a restore puts them back with their ids.</li>
 *     <li>All of them only until the scores are published (409 naming the step to take), and each writes its
 *     audit event in the same transaction.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class ManageScoringHistoryService implements ManageScoringHistoryUseCase {

    static final String DELETED = "deleted";
    static final String RESTORED = "restored";

    private final ScoreRecordingRules rules;
    private final ScoringHistoryRepositoryPort historyRepository;
    private final ScoringHistoryArchivePort archive;
    private final ScoringUserLookupPort userLookup;
    private final ScoringAuditPort audit;
    private final PersonScoreHolds holds;
    private final ScoreLockPort scoreLocks;
    private final Clock clock;

    @Override
    @Transactional
    public ScoringHistoryEntry correct(@NonNull Integer competitionId, @NonNull Integer scoreId, @NonNull Double points,
                                       String reason, @NonNull String username) {
        String why = Reason.of(reason);
        ScoringCompetition initial = rules.competition(competitionId);
        ScoringHistoryEntry original = liveRow(competitionId, scoreId);
        initial.assertScoresCanChange();
        scoreLocks.lock(competitionId, original.getCompetitorId(), original.getScoringCriterionId());
        ScoringCompetition competition = lockForChange(competitionId);
        if (historyRepository.isReplaced(scoreId)) {
            throw StateConflictException.correctedMeanwhile();
        }
        ScoringCriterion criterion = rules.criterion(original.getScoringCriterionId())
            .orElseThrow(() -> EntityNotFoundException.scoringCriterion(original.getScoringCriterionId()));
        criterion.checkPoints(points);

        Integer userId = userId(username);
        Instant now = Instant.now(clock);
        ScoringHistoryEntry correction = historyRepository.saveCorrection(ScoringHistoryEntry.builder()
            .competitionId(competitionId)
            .competitorId(original.getCompetitorId())
            .scoringCriterionId(original.getScoringCriterionId())
            .scoringCriterionName(criterion.getName())
            .pointsGiven(points)
            // the score time stays, so the chart keeps the step in its place
            .createdAt(original.getCreatedAt())
            .addedByUserId(userId)
            .replacesId(scoreId)
            .correctedAt(now)
            .reason(why)
            .build());
        holds.holdIfChecked(competition, correction, now);

        Map<String, Object> details = ScoringAuditDetails.ofScore(competition, original.getCompetitorId(),
            original.getScoringCriterionId(), criterion.getName());
        details.put("replaced_score_id", scoreId);
        details.put("correction_score_id", correction.getId());
        details.put("old_points", original.getPointsGiven());
        details.put("new_points", points);
        details.put("score_time", original.getCreatedAt().toInstant().toString());
        details.put("corrected_at", now.toString());
        details.put("reason", why);
        audit.record(ScoringAuditAction.SCORE_CORRECTED, competitionId, details);
        return correction;
    }

    @Override
    @Transactional
    public DeletedScores deleteOne(@NonNull Integer competitionId, @NonNull Integer scoreId, String reason,
                                   @NonNull String username) {
        String why = Reason.of(reason);
        ScoringCompetition initial = rules.competition(competitionId);
        ScoringHistoryEntry row = liveRow(competitionId, scoreId);
        initial.assertScoresCanChange();
        List<Integer> heads = archive.lockRows(competitionId, List.of(scoreId));
        ScoringCompetition competition = lockForChange(competitionId);
        if (heads.isEmpty()) {
            throw StateConflictException.replacedRow();
        }
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("score_id", scoreId);
        DeletedScores deleted = move(competition, heads, filter, why, username);
        ScoringHistoryEntry nowCurrent = historyRepository
            .findCurrent(competitionId, row.getCompetitorId(), row.getScoringCriterionId()).orElse(null);
        return new DeletedScores(deleted.batchId(), deleted.matched(), deleted.removed(), nowCurrent);
    }

    @Override
    @Transactional
    public DeletedScores deleteMatching(@NonNull Integer competitionId, @NonNull HistoryFilter filter, long expectedCount, String competitionName,
                                        String reason, @NonNull String username) {
        String why = Reason.of(reason);
        // Refuse an invalid request before locking a potentially large set of rows. Check the name again
        // under the shared competition lock in case an administrator renamed it while this request waited.
        ScoringCompetition initial = rules.competition(competitionId);
        initial.assertScoresCanChange();
        checkName(initial, competitionName);
        HistoryFilter selecting = filter.forDeleting();
        List<Integer> heads = archive.lockMatchingRows(competitionId, selecting);
        ScoringCompetition competition = lockForChange(competitionId);
        checkName(competition, competitionName);
        if (heads.size() != expectedCount) {
            throw StateConflictException.countChanged(expectedCount, heads.size());
        }
        if (heads.isEmpty()) {
            return new DeletedScores(null, 0, List.of(), null);
        }
        return move(competition, heads, describe(selecting), why, username);
    }

    @Override
    @Transactional
    public List<ScoringHistoryEntry> restore(@NonNull Integer competitionId, @NonNull List<Integer> ids, String reason,
                                             @NonNull String username) {
        String why = Reason.of(reason);
        rules.competition(competitionId).assertScoresCanChange();
        Set<Integer> requested = new LinkedHashSet<>(ids);
        List<Integer> chains = archive.lockDeletedChains(competitionId, requested);
        ScoringCompetition competition = lockForChange(competitionId);
        for (Integer id : requested) {
            if (!chains.contains(id)) {
                throw EntityNotFoundException.deletedScore(competitionId, id);
            }
        }
        Integer userId = userId(username);
        Instant now = Instant.now(clock);
        List<ScoringHistoryEntry> restored = archive.restoreFromArchive(chains);
        checkMaximum(chains);
        UUID batchId = UUID.randomUUID();
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("score_ids", List.copyOf(requested));
        archive.recordBatch(batchId, competitionId, RESTORED, filter, why, userId, now, chains);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("batch_id", batchId.toString());
        details.put("count", restored.size());
        details.put("score_ids", chains);
        details.put("reason", why);
        audit.record(ScoringAuditAction.SCORES_RESTORED, competitionId, details);
        return restored;
    }

    private DeletedScores move(ScoringCompetition competition, List<Integer> heads, Map<String, Object> filter,
                               String reason, String username) {
        Integer userId = userId(username);
        Instant now = Instant.now(clock);
        UUID batchId = UUID.randomUUID();
        List<ScoringHistoryEntry> removed = archive.moveChainsToArchive(heads, batchId, userId, now);
        checkMaximum(heads);
        archive.recordBatch(batchId, competition.getId(), DELETED, filter, reason, userId, now,
            removed.stream().map(ScoringHistoryEntry::getId).toList());

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("batch_id", batchId.toString());
        details.put("filter", filter);
        details.put("count", heads.size());
        details.put("rows_moved", removed.size());
        details.put("reason", reason);
        audit.record(ScoringAuditAction.SCORES_DELETED, competition.getId(), details);
        return new DeletedScores(batchId, heads.size(), removed, null);
    }

    private ScoringCompetition lockForChange(Integer competitionId) {
        ScoringCompetition competition = rules.competitionForScoring(competitionId);
        competition.assertScoresCanChange();
        return competition;
    }

    private static void checkName(ScoringCompetition competition, String competitionName) {
        if (!competition.getName().equals(competitionName)) {
            throw new StateConflictException("Type the current competition name to confirm deletion.");
        }
    }

    private void checkMaximum(List<Integer> movedIds) {
        if (archive.exceedsMaximumAfterMove(movedIds)) {
            throw new StateConflictException("This change would make a score exceed the maximum for its criterion.");
        }
    }

    private static Map<String, Object> describe(HistoryFilter filter) {
        Map<String, Object> described = new LinkedHashMap<>();
        if (filter.competitorId() != null) {
            described.put("competitor_id", filter.competitorId());
        }
        if (filter.criterionId() != null) {
            described.put("criteria_id", filter.criterionId());
        }
        if (filter.from() != null) {
            described.put("from", filter.from().toString());
        }
        if (filter.to() != null) {
            described.put("to", filter.to().toString());
        }
        return described;
    }

    private ScoringHistoryEntry liveRow(Integer competitionId, Integer scoreId) {
        return historyRepository.findById(scoreId)
            .filter(entry -> competitionId.equals(entry.getCompetitionId()))
            .orElseThrow(() -> EntityNotFoundException.score(competitionId, scoreId));
    }

    private Integer userId(String username) {
        return ScoringUsers.idOf(userLookup, username);
    }
}
