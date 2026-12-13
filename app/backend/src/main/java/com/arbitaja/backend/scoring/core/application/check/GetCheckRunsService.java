package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckTargets;
import com.arbitaja.backend.scoring.core.domain.model.check.CompetitorVariables;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.domain.model.check.TargetHost;
import com.arbitaja.backend.scoring.core.port.in.check.GetCheckRunsUseCase;
import com.arbitaja.backend.scoring.core.port.out.check.CheckRunRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.check.ScoreHoldRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The Checks tab's data (spec 0023): latest runs, open holds, the targets competitors' variables can't fill,
 * the agents with their last poll, and the current scores for viewers who may see them (spec 0035).
 */
@Service
@RequiredArgsConstructor
public class GetCheckRunsService implements GetCheckRunsUseCase {

    private final ScoreRecordingRules rules;
    private final CheckSetupRepositoryPort setup;
    private final CheckRunRepositoryPort runs;
    private final ScoreHoldRepositoryPort holds;
    private final ScoringHistoryRepositoryPort history;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public CheckRunsStatus status(@NonNull Integer competitionId, boolean withScores) {
        ScoringCompetition competition = rules.competition(competitionId);
        Map<Integer, TargetHost> hosts = setup.findHosts(competitionId).stream()
            .collect(Collectors.toMap(TargetHost::getId, Function.identity()));
        List<CompetitorVariables> competitors = setup.findVariables(competitionId);
        List<Unfilled> unfilled = new ArrayList<>();
        for (ScoringCheck check : setup.findChecks(competitionId)) {
            TargetHost host = check.getTargetHostId() == null ? null : hosts.get(check.getTargetHostId());
            if (check.getTargetHostId() != null && host == null) {
                continue;
            }
            for (CompetitorVariables competitor : competitors) {
                List<String> missing = CheckTargets.missing(check, host, competitor);
                if (!missing.isEmpty()) {
                    unfilled.add(new Unfilled(check.getId(), competitor.competitorId(), missing));
                }
            }
        }
        Instant now = Instant.now(clock);
        return new CheckRunsStatus(competition.getAgentScoringClosedAt(), competition.agentScoresRecordAt(now),
            runs.findInCompetition(competitionId), holds.findOpenInCompetition(competitionId), unfilled,
            setup.findAgents(competitionId), withScores ? history.findCurrentInCompetition(competitionId) : null);
    }
}
