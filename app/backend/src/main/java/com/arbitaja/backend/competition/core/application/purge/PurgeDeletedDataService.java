package com.arbitaja.backend.competition.core.application.purge;

import com.arbitaja.backend.competition.core.domain.enums.CompetitionAuditAction;
import com.arbitaja.backend.competition.core.domain.model.Competition;
import com.arbitaja.backend.competition.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.competition.core.domain.model.PurgeResult;
import com.arbitaja.backend.competition.core.port.in.purge.PurgeDeletedDataUseCase;
import com.arbitaja.backend.competition.core.port.out.audit.CompetitionAuditPort;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.competitor.CompetitorRepositoryPort;
import com.arbitaja.backend.competition.core.port.out.purge.AccessDataPurgePort;
import com.arbitaja.backend.competition.core.port.out.purge.ScoringDataPurgePort;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The daily purge (spec 0024, decisions/0027.*). Each module removes its own rows through a port, in
 * foreign-key order: scoring first (scores, agents, checks, criterion links), then PAM (role assignments,
 * keys, agents' script users), then the competition and its memberships, then the competitors and criteria
 * nothing else uses. One run is one transaction with one {@code DELETED_DATA_PURGED} audit event; after it
 * nothing can be restored.
 */
@Service
@RequiredArgsConstructor
@Log4j2
public class PurgeDeletedDataService implements PurgeDeletedDataUseCase {

    private final CompetitionRepositoryPort competitionRepository;
    private final CompetitorRepositoryPort competitorRepository;
    private final ScoringDataPurgePort scoringPurge;
    private final AccessDataPurgePort accessPurge;
    private final CompetitionAuditPort audit;
    private final DeletedDataRetention retention;
    private final Clock clock;

    @Override
    @Transactional
    public PurgeResult purge() {
        Instant cutoff = retention.cutoff(Instant.now(clock));
        List<String> names = new ArrayList<>();
        Set<Integer> competitors = new LinkedHashSet<>();
        Set<Integer> criteria = new LinkedHashSet<>();
        long scores = 0;
        for (Integer competitionId : competitionRepository.findDeletedBefore(cutoff)) {
            String name = competitionRepository.findDeletedById(competitionId).map(Competition::getName)
                .orElse("#" + competitionId);
            ScoringDataPurgePort.PurgedScoring scoring = scoringPurge.purgeCompetition(competitionId);
            accessPurge.purgeCompetition(competitionId, scoring.agentUserIds());
            competitors.addAll(competitionRepository.purge(competitionId));
            criteria.addAll(scoring.criterionIds());
            scores += scoring.scores();
            names.add(name);
        }
        long removedCompetitors = competitors.isEmpty() ? 0 : competitorRepository.purgeUnused(competitors);
        long removedCriteria = scoringPurge.purgeUnusedCriteria(criteria);
        long deletedRows = scoringPurge.purgeDeletedScoresBefore(cutoff);

        PurgeResult result = new PurgeResult(names, scores, removedCompetitors, removedCriteria, deletedRows);
        if (!result.isEmpty()) {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("competition_names", names);
            details.put("score_count", scores);
            details.put("competitor_count", removedCompetitors);
            details.put("criterion_count", removedCriteria);
            details.put("deleted_score_row_count", deletedRows);
            details.put("retention_days", retention.days());
            audit.record(CompetitionAuditAction.DELETED_DATA_PURGED, null, details);
            log.info("Purged deleted data: {}", details);
        }
        return result;
    }
}
