package com.arbitaja.backend.scoring.core.application.dashboard;

import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.model.CompetitionScoringCriteriaResults;
import com.arbitaja.backend.scoring.core.domain.model.CompetitorCriteriaResults;
import com.arbitaja.backend.scoring.core.domain.model.CompetitorDashboard;
import com.arbitaja.backend.scoring.core.domain.model.CriterionResult;
import com.arbitaja.backend.scoring.core.domain.model.DashboardResultPoint;
import com.arbitaja.backend.scoring.core.domain.model.DashboardResultRow;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetitor;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringDashboard;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.in.dashboard.GetScoringDashboardUseCase;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.CompetitionScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringDashboardQueryPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitorLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Application service for scoring dashboard projections.
 *
 * <p>The running-total chart is computed entirely in Postgres with a window-function
 * query on {@link ScoringDashboardQueryPort#findHistoryForCompetition}: each row already
 * carries the cumulative score for its competitor at that timestamp, so this service
 * only needs to bucket rows by competitor in a single linear pass.</p>
 *
 * <p>The criteria-result views use the latest-per-criterion queries ({@code DISTINCT ON}),
 * one query each. All three views count scores only up to the same viewer cutoff
 * ({@link #cutoffFor}), so the chart's last total always equals the Criteria sum
 * (spec 0026).</p>
 */
@Service
@RequiredArgsConstructor
public class GetScoringDashboardService implements GetScoringDashboardUseCase {

    private final ScoringCompetitionLookupPort competitionLookup;
    private final ScoringCompetitorLookupPort competitorLookup;
    private final CompetitionScoringCriterionRepositoryPort competitionCriterionRepository;
    private final ScoringDashboardQueryPort scoringDashboardQuery;
    private final CheckSetupRepositoryPort checkSetup;

    /** No cutoff: agent scoring is still open, so scores up to the present count. */
    private static final Timestamp NO_CUTOFF = Timestamp.from(Instant.parse("9999-12-31T00:00:00Z"));

    @Override
    public ScoringDashboard getDashboard(@NonNull Integer competitionId, boolean viewerSeesUnpublished) {
        ScoringCompetition competition = competitionLookup.findById(competitionId)
            .orElseThrow(() -> EntityNotFoundException.competition(competitionId));

        Timestamp cutoff = cutoffFor(competition, viewerSeesUnpublished);

        List<ScoringCompetitor> competitors = competitorLookup.findByCompetitionId(competitionId);
        List<DashboardResultRow> rows = scoringDashboardQuery.findHistoryForCompetition(competitionId, cutoff);

        Map<Integer, List<DashboardResultRow>> rowsByCompetitor = new HashMap<>();
        for (DashboardResultRow row : rows) {
            rowsByCompetitor.computeIfAbsent(row.getCompetitorId(), id -> new ArrayList<>()).add(row);
        }

        Set<CompetitorDashboard> competitorDashboards = new LinkedHashSet<>();
        for (ScoringCompetitor competitor : competitors) {
            List<DashboardResultRow> competitorRows = rowsByCompetitor.getOrDefault(competitor.getId(), List.of());
            competitorDashboards.add(buildCompetitorDashboard(competitor, competitorRows));
        }

        return ScoringDashboard.builder()
            .competitionId(competition.getId())
            .competitionName(competition.getName())
            .competitors(competitorDashboards)
            .build();
    }

    @Override
    public CompetitionScoringCriteriaResults getCriteriaResultsForCompetition(@NonNull Integer competitionId, boolean viewerSeesUnpublished) {
        ScoringCompetition competition = assertViewerCanSeeScores(competitionId, viewerSeesUnpublished);

        List<ScoringCompetitor> competitors = competitorLookup.findByCompetitionId(competitionId);
        List<ScoringCriterion> criteria = competitionCriterionRepository.findCriteriaForCompetition(competitionId);
        List<ScoringHistoryEntry> latestEntries = scoringDashboardQuery.findLatestPerCompetitorAndCriterion(
            competitionId, cutoffFor(competition, viewerSeesUnpublished));

        Map<Integer, Map<Integer, ScoringHistoryEntry>> latestByCompetitorAndCriterion = new HashMap<>();
        for (ScoringHistoryEntry entry : latestEntries) {
            latestByCompetitorAndCriterion
                .computeIfAbsent(entry.getCompetitorId(), id -> new HashMap<>())
                .put(entry.getScoringCriterionId(), entry);
        }

        Set<CompetitorCriteriaResults> competitorResults = new LinkedHashSet<>();
        for (ScoringCompetitor competitor : competitors) {
            Map<Integer, ScoringHistoryEntry> entriesForCompetitor =
                latestByCompetitorAndCriterion.getOrDefault(competitor.getId(), Map.of());
            competitorResults.add(buildCompetitorCriteriaResults(competitor, criteria, entriesForCompetitor, viewerSeesUnpublished));
        }

        return CompetitionScoringCriteriaResults.builder()
            .competitionId(competition.getId())
            .competitionName(competition.getName())
            .competitors(competitorResults)
            .build();
    }

    @Override
    public CompetitorCriteriaResults getCriteriaResultsForCompetitor(@NonNull Integer competitionId, @NonNull Integer competitorId, boolean viewerSeesUnpublished) {
        ScoringCompetition competition = assertViewerCanSeeScores(competitionId, viewerSeesUnpublished);

        ScoringCompetitor competitor = competitorLookup.findById(competitorId)
            .orElseThrow(() -> EntityNotFoundException.competitor(competitorId));
        if (!competitorLookup.isCompetitorInCompetition(competitionId, competitorId)) {
            throw EntityNotFoundException.competitorInCompetition(competitionId, competitorId);
        }

        List<ScoringCriterion> criteria = competitionCriterionRepository.findCriteriaForCompetition(competitionId);
        List<ScoringHistoryEntry> entries = scoringDashboardQuery.findLatestPerCriterionForCompetitor(
            competitionId, competitorId, cutoffFor(competition, viewerSeesUnpublished));

        Map<Integer, ScoringHistoryEntry> entriesByCriterion = new HashMap<>();
        for (ScoringHistoryEntry entry : entries) {
            entriesByCriterion.put(entry.getScoringCriterionId(), entry);
        }

        return buildCompetitorCriteriaResults(competitor, criteria, entriesByCriterion, viewerSeesUnpublished);
    }

    /**
     * The one cutoff for a viewer, shared by the chart and the per-criterion results so they
     * always count the same scores (spec 0026): viewers who see unpublished results, and
     * everyone once the scores are published, see up to the end of scoring; until then the
     * public sees up to {@code score_showtime} (or the end time when it is empty).
     */
    private Timestamp cutoffFor(ScoringCompetition competition, boolean viewerSeesUnpublished) {
        if (viewerSeesUnpublished || competition.isScorePublished()) {
            return endOfScoring(competition);
        }
        return competition.getScoreShowtime() != null ? competition.getScoreShowtime() : competition.getEndTime();
    }

    /**
     * The end time, or for a competition with checks the end of agent scoring (spec 0023): the
     * later of the end time and the close time, and no cutoff while it is open. Competitions
     * without checks can't record after the end time, so they keep the end time.
     */
    private Timestamp endOfScoring(ScoringCompetition competition) {
        if (competition.getEndTime() == null || !checkSetup.competitionHasChecks(competition.getId())) {
            return competition.getEndTime();
        }
        Instant closedAt = competition.getAgentScoringClosedAt();
        if (closedAt == null) {
            return NO_CUTOFF;
        }
        Instant end = competition.getEndTime().toInstant();
        return Timestamp.from(closedAt.isAfter(end) ? closedAt : end);
    }

    private ScoringCompetition assertViewerCanSeeScores(Integer competitionId, boolean viewerSeesUnpublished) {
        ScoringCompetition competition = competitionLookup.findById(competitionId)
            .orElseThrow(() -> EntityNotFoundException.competition(competitionId));

        if (!viewerSeesUnpublished && !competition.isScorePublished()) {
            throw com.arbitaja.backend.scoring.core.domain.exception.ForbiddenException.scoresNotPublished();
        }
        return competition;
    }

    private CompetitorDashboard buildCompetitorDashboard(ScoringCompetitor competitor, List<DashboardResultRow> rows) {
        List<DashboardResultPoint> resultPoints = new ArrayList<>(rows.size());
        for (DashboardResultRow row : rows) {
            resultPoints.add(DashboardResultPoint.builder()
                .timestamp(row.getTimestamp())
                .pointAmount(row.getRunningTotal())
                .build());
        }

        Double totalScore = rows.isEmpty() ? 0.0 : rows.getLast().getRunningTotal();

        return CompetitorDashboard.builder()
            .competitorId(competitor.getId())
            .competitorName(competitor.resolvedDisplayName())
            .totalScore(totalScore)
            .results(resultPoints)
            .build();
    }

    private CompetitorCriteriaResults buildCompetitorCriteriaResults(
        ScoringCompetitor competitor,
        List<ScoringCriterion> criteria,
        Map<Integer, ScoringHistoryEntry> entriesByCriterion,
        boolean showRecordedBy
    ) {
        Set<CriterionResult> results = new LinkedHashSet<>();
        for (ScoringCriterion criterion : criteria) {
            ScoringHistoryEntry entry = entriesByCriterion.get(criterion.getId());
            results.add(CriterionResult.builder()
                .criterionId(criterion.getId())
                .criterionName(criterion.getName())
                .points(entry == null ? 0.0 : entry.getPointsGiven())
                .totalPoints(criterion.getTotalPoints())
                .recordedBy(showRecordedBy && entry != null ? entry.getAddedByUsername() : null)
                .build());
        }

        return CompetitorCriteriaResults.builder()
            .competitorId(competitor.getId())
            .competitorName(competitor.resolvedDisplayName())
            .criteria(results)
            .build();
    }
}
