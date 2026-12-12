package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode;
import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.port.in.history.RecordScoringHistoryUseCase;
import com.arbitaja.backend.scoring.core.port.out.criterion.CompetitionScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.criterion.ScoringCriterionRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitionLookupPort;
import com.arbitaja.backend.scoring.core.port.out.lookup.ScoringCompetitorLookupPort;
import com.arbitaja.backend.scoring.core.port.out.security.ScoringPermissionGatewayPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;

/**
 * Application service for recording new scoring history entries.
 *
 * <p>Checks the key first: its competition limit, and RECORD_SCORING_RESULTS for its user in the
 * competition (CheckAccess). Then validates that the competition exists and is active, that the criterion exists and is
 * part of the competition, the points are not negative and within the criterion's bounds, and that the
 * competitor is enrolled in the competition.</p>
 */
@Service
@RequiredArgsConstructor
public class RecordScoringHistoryService implements RecordScoringHistoryUseCase {

    private final ScoringCompetitionLookupPort competitionLookup;
    private final ScoringCompetitorLookupPort competitorLookup;
    private final ScoringCriterionRepositoryPort scoringCriterionRepository;
    private final CompetitionScoringCriterionRepositoryPort competitionCriterionRepository;
    private final ScoringHistoryRepositoryPort scoringHistoryRepository;
    private final ScoringPermissionGatewayPort permissionGateway;
    private final Clock clock;

    @Override
    @Transactional
    public ScoringHistoryEntry recordScore(@NonNull RecordScoringCommand command) {
        // RBAC first (spec 0005): the key's competition limit, then CheckAccess for its user.
        if (command.getCompetitionLimit() != null && !command.getCompetitionLimit().equals(command.getCompetitionId())) {
            throw ForbiddenException.keyLimitedToOtherCompetition(command.getCompetitionLimit());
        }
        if (!permissionGateway.userHasPermissions(command.getRecordedByUsername(),
            new ScoringPermissionCode[]{ScoringPermissionCode.RECORD_SCORING_RESULTS}, command.getCompetitionId())) {
            throw ForbiddenException.cannotRecordIn(command.getCompetitionId());
        }

        ScoringCompetition competition = competitionLookup.findById(command.getCompetitionId())
            .orElseThrow(() -> EntityNotFoundException.competition(command.getCompetitionId()));
        ScoringCriterion criterion = scoringCriterionRepository.findById(command.getScoringCriterionId())
            .orElseThrow(() -> EntityNotFoundException.scoringCriterion(command.getScoringCriterionId()));
        // Only criteria of this competition count anywhere (spec 0017).
        if (!competitionCriterionRepository.isLinked(command.getCompetitionId(), command.getScoringCriterionId())) {
            throw EntityNotFoundException.criterionNotInCompetition(command.getCompetitionId(), command.getScoringCriterionId());
        }

        if (criterion.getTotalPoints() != null
            && (command.getPoints() < 0 || command.getPoints() > criterion.getTotalPoints())) {
            throw ValidationException.pointsOutOfRange(criterion.getTotalPoints());
        }
        if (command.getPoints() < 0) {
            throw ValidationException.negativePoints();
        }

        if (competitorLookup.findById(command.getCompetitorId()).isEmpty()) {
            throw EntityNotFoundException.competitor(command.getCompetitorId());
        }

        if (!competitorLookup.isCompetitorInCompetition(command.getCompetitionId(), command.getCompetitorId())) {
            throw EntityNotFoundException.competitorInCompetition(command.getCompetitionId(), command.getCompetitorId());
        }

        Instant now = Instant.now(clock);
        if (!competition.isActiveAt(now)) {
            throw ValidationException.competitionNotActive();
        }

        ScoringHistoryEntry entry = ScoringHistoryEntry.builder()
            .competitionId(command.getCompetitionId())
            .competitorId(command.getCompetitorId())
            .scoringCriterionId(command.getScoringCriterionId())
            .scoringCriterionName(criterion.getName())
            .pointsGiven(command.getPoints())
            .createdAt(Timestamp.from(now))
            .addedByUserId(command.getRecordedByUserId())
            .build();

        return scoringHistoryRepository.save(entry);
    }
}
