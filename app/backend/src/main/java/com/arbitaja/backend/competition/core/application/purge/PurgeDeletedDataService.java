package com.arbitaja.backend.competition.core.application.purge;

import com.arbitaja.backend.competition.core.domain.model.DeletedDataRetention;
import com.arbitaja.backend.competition.core.domain.model.PurgeResult;
import com.arbitaja.backend.competition.core.port.in.purge.PurgeDeletedDataUseCase;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The daily purge (spec 0024, decisions/0027.*). Each deleted competition past the retention is removed in its
 * own transaction with its own {@code DELETED_DATA_PURGED} event ({@link PurgeDeletedDataSteps#purgeCompetition}).
 * One that fails is logged and rolled back alone: it stays deleted and restorable, and the next run tries it
 * again, while the others go (spec 0041). Then, in one more transaction, the competitors and criteria the purged
 * competitions left unused and the old deleted score rows of live competitions go, with one more event. After a
 * competition's transaction commits, nothing of it can be restored.
 *
 * <p>Deliberately not {@code @Transactional}: the steps run in their own transactions, and one here would only hold
 * a second database connection for the whole run.
 */
@Service
@RequiredArgsConstructor
@Log4j2
public class PurgeDeletedDataService implements PurgeDeletedDataUseCase {

    private final CompetitionRepositoryPort competitionRepository;
    private final PurgeDeletedDataSteps steps;
    private final DeletedDataRetention retention;
    private final Clock clock;

    @Override
    public PurgeResult purge() {
        Instant cutoff = retention.cutoff(Instant.now(clock));
        List<String> names = new ArrayList<>();
        List<Integer> failed = new ArrayList<>();
        Set<Integer> competitors = new LinkedHashSet<>();
        Set<Integer> criteria = new LinkedHashSet<>();
        long scores = 0;
        for (Integer competitionId : competitionRepository.findDeletedBefore(cutoff)) {
            try {
                Optional<PurgeDeletedDataSteps.PurgedCompetition> removed =
                    steps.purgeCompetition(competitionId, cutoff, retention.days());
                if (removed.isEmpty()) {
                    continue;
                }
                PurgeDeletedDataSteps.PurgedCompetition purged = removed.orElseThrow();
                names.add(purged.name());
                scores += purged.scores();
                competitors.addAll(purged.competitorIds());
                criteria.addAll(purged.criterionIds());
            } catch (RuntimeException e) {
                failed.add(competitionId);
                log.error("Could not purge deleted competition {}; it stays deleted and is tried again on the next run",
                    competitionId, e);
            }
        }
        PurgeDeletedDataSteps.PurgedLeftovers leftovers = steps.purgeLeftovers(competitors, criteria, cutoff,
            retention.days());

        PurgeResult result = new PurgeResult(names, scores, leftovers.competitors(), leftovers.criteria(),
            leftovers.deletedScoreRows(), failed);
        if (!result.isEmpty() || !failed.isEmpty()) {
            log.info("Purged deleted data: {}", result);
        }
        return result;
    }
}
