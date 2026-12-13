package com.arbitaja.backend.scoring.core.application.agent;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.port.in.agent.CloseAgentScoringUseCase;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Closes agent scoring at the end time or later, and reopens it (spec 0023, decisions/0028.*). Both are
 * refused while the competition is archived, and audited.
 */
@Service
@RequiredArgsConstructor
public class CloseAgentScoringService implements CloseAgentScoringUseCase {

    private final ScoreRecordingRules rules;
    private final CheckSetupRepositoryPort setup;
    private final ScoringUserLookupPort userLookup;
    private final ScoringAuditPort audit;
    private final Clock clock;

    @Override
    @Transactional
    public void close(@NonNull Integer competitionId, @NonNull String username) {
        Integer userId = userLookup.findUserId(username).orElseThrow(AuthenticationRequiredException::new);
        ScoringCompetition competition = changeable(competitionId);
        Instant now = Instant.now(clock);
        if (competition.getAgentScoringClosedAt() != null) {
            throw StateConflictException.agentScoringAlreadyClosed(competition.getName());
        }
        if (competition.getEndTime() == null || now.isBefore(competition.getEndTime().toInstant())) {
            throw StateConflictException.closeBeforeEnd(competition.getName());
        }
        setup.setAgentScoringClosed(competitionId, now, userId);
        audit.record(ScoringAuditAction.AGENT_SCORING_CLOSED, competitionId, details(competition));
    }

    @Override
    @Transactional
    public void reopen(@NonNull Integer competitionId) {
        ScoringCompetition competition = changeable(competitionId);
        if (competition.getAgentScoringClosedAt() == null) {
            throw StateConflictException.agentScoringNotClosed(competition.getName());
        }
        setup.setAgentScoringClosed(competitionId, null, null);
        Map<String, Object> details = details(competition);
        details.put("closed_at", competition.getAgentScoringClosedAt().toString());
        audit.record(ScoringAuditAction.AGENT_SCORING_REOPENED, competitionId, details);
    }

    private ScoringCompetition changeable(Integer competitionId) {
        ScoringCompetition competition = rules.competition(competitionId);
        if (competition.isArchived()) {
            throw StateConflictException.archived(competition.getName());
        }
        return competition;
    }

    private static Map<String, Object> details(ScoringCompetition competition) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        return details;
    }
}
