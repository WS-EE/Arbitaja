package com.arbitaja.backend.scoring.core.application.builtin;

import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.port.out.agent.AgentAccountPort;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Creates the Server Built-in Agent of a competition and renews its key, by the backend itself (spec 0042):
 * the agent row in scoring, the account and key through PAM's system path (decisions/0037.*). Runs in the
 * caller's transaction; the caller writes the key file after the commit.
 */
@Component
@RequiredArgsConstructor
class BuiltinAgentAccounts {

    /** As for agents people register: keys outlast the end time by a week, for marking after the end. */
    static final Duration KEY_AFTER_END = Duration.ofDays(7);

    private final CheckSetupRepositoryPort setup;
    private final AgentAccountPort accounts;
    private final ScoringAuditPort audit;
    private final Clock clock;

    /** The new agent and its key's secret. */
    record Created(ScoringAgent agent, String keySecret) {
        @Override
        public String toString() {
            return "Created[agent=" + agent.getId() + "]";
        }
    }

    Created create(@NonNull ScoringCompetition competition) {
        AgentAccountPort.Account account = accounts.createBuiltin(competition.getId(), keyExpiry(competition.getEndTime().toInstant()));
        ScoringAgent saved = setup.saveAgent(ScoringAgent.builder()
            .competitionId(competition.getId())
            .name(ScoringAgent.BUILTIN_NAME)
            .userId(account.userId())
            .username(account.username())
            .enabled(true)
            .allowedAddresses(List.of())
            .roundIntervalSeconds(ScoringAgent.DEFAULT_ROUND_INTERVAL_SECONDS)
            .concurrency(ScoringAgent.DEFAULT_CONCURRENCY)
            .createdAt(Instant.now(clock))
            // Never the default by itself: only Make default makes it one (decisions/0038.*).
            .defaultAgent(false)
            .builtin(true)
            .build());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("agent_id", saved.getId());
        details.put("agent_name", saved.getName());
        details.put("username", saved.getUsername());
        details.put("key_prefix", account.key().keyPrefix());
        details.put("builtin", true);
        audit.record(ScoringAuditAction.SCORING_AGENT_REGISTERED, competition.getId(), details);
        return new Created(saved, account.key().secret());
    }

    /** Keep a working file's key active until the agent first uses the new one. */
    AgentAccountPort.Key renew(@NonNull Integer competitionId, @NonNull String competitionName, @NonNull Integer agentId,
                               @NonNull Integer userId, @NonNull Instant endTime, boolean recoverMissingKey) {
        AgentAccountPort.Key key = accounts.renewBuiltinKey(userId, competitionId, keyExpiry(endTime), recoverMissingKey);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competitionName);
        details.put("agent_id", agentId);
        details.put("agent_name", ScoringAgent.BUILTIN_NAME);
        details.put("key_prefix", key.keyPrefix());
        details.put("builtin", true);
        audit.record(ScoringAuditAction.SCORING_AGENT_KEY_RENEWED, competitionId, details);
        return key;
    }

    static Instant keyExpiry(Instant endTime) {
        return endTime.plus(KEY_AFTER_END);
    }
}
