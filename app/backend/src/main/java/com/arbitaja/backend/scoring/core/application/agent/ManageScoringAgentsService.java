package com.arbitaja.backend.scoring.core.application.agent;

import com.arbitaja.backend.scoring.core.application.builtin.BuiltinAgentMaintenance;
import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.application.check.UniqueNames;
import com.arbitaja.backend.scoring.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.check.AgentMode;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.port.in.agent.ManageScoringAgentsUseCase;
import com.arbitaja.backend.scoring.core.port.out.agent.AgentAccountPort;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A competition's scoring agents (spec 0023). The agent's account, its scorer role and its keys belong to PAM,
 * which applies its own rules (escalation, separation of duties, key lifetime) and audits them; this service
 * keeps the agent's settings and audits those.
 */
@Service
@RequiredArgsConstructor
public class ManageScoringAgentsService implements ManageScoringAgentsUseCase {

    /** Agent keys outlast the end time by a week, for marking after the end. */
    static final Duration KEY_AFTER_END = Duration.ofDays(7);

    private final ScoreRecordingRules rules;
    private final CheckSetupRepositoryPort setup;
    private final AgentAccountPort accounts;
    private final ScoringAuditPort audit;
    private final BuiltinAgentMaintenance builtinAgent;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public List<AgentView> listAgents(@NonNull Integer competitionId) {
        rules.competition(competitionId);
        return setup.findAgents(competitionId).stream()
            .map(agent -> view(agent, setup.findCompetitorsOfAgent(agent.getId())))
            .toList();
    }

    @Override
    @Transactional
    public RegisteredAgent registerAgent(@NonNull Integer competitionId, @NonNull AgentCommand command) {
        ScoringCompetition competition = rules.competitionForRoutingChange(competitionId);
        List<ScoringAgent> existingAgents = setup.findAgents(competitionId);
        // The built-in agent doesn't count: the first agent a person registers becomes the default
        // (decisions/0038.*), unless someone already made the built-in agent the default.
        boolean first = existingAgents.stream().allMatch(agent -> agent.isBuiltin() && !agent.isDefaultAgent());
        ScoringAgent draft = ScoringAgent.builder()
            .competitionId(competitionId)
            .name(command.name() == null ? null : command.name().trim())
            .enabled(command.enabled() == null || command.enabled())
            .allowedAddresses(addresses(command.allowedAddresses()))
            .roundIntervalSeconds(command.roundIntervalSeconds() == null
                ? ScoringAgent.DEFAULT_ROUND_INTERVAL_SECONDS : command.roundIntervalSeconds())
            .concurrency(command.concurrency() == null ? ScoringAgent.DEFAULT_CONCURRENCY : command.concurrency())
            .createdAt(Instant.now(clock))
            // The first agent becomes the competition's default (spec 0030).
            .defaultAgent(first)
            .build();
        draft.validate();
        assertNotReserved(draft.getName());
        UniqueNames.assertFree(existingAgents, ScoringAgent::getName, ScoringAgent::getId, "scoring agent",
            draft.getName(), null);
        AgentAccountPort.Account account = accounts.create(competitionId, draft.getName(), keyExpiry(competition));
        ScoringAgent saved = setup.saveAgent(draft.toBuilder()
            .userId(account.userId())
            .username(account.username())
            .build());
        List<Integer> competitorIds = replaceCompetitors(competitionId, saved, command.competitorIds());
        Map<String, Object> details = details(competition, saved);
        details.put("key_prefix", account.key().keyPrefix());
        details.put("competitor_ids", competitorIds);
        audit.record(ScoringAuditAction.SCORING_AGENT_REGISTERED, competitionId, details);
        AgentAccountPort.Key key = account.key();
        return new RegisteredAgent(saved, new NewKey(key.keyId(), key.keyPrefix(), key.secret(), key.expiresAt()),
            competitorIds);
    }

    @Override
    @Transactional
    public AgentView updateAgent(@NonNull Integer competitionId, @NonNull Integer agentId,
                                    @NonNull AgentCommand command) {
        ScoringCompetition competition = rules.competitionForRoutingChange(competitionId);
        ScoringAgent existing = agent(competitionId, agentId);
        String name = command.name() == null ? existing.getName() : command.name().trim();
        boolean renamed = !name.equals(existing.getName());
        if (existing.isBuiltin()) {
            // Its run settings only: it has no name or address limits of its own (spec 0042).
            if (renamed) {
                throw StateConflictException.builtinAgent("can't be renamed");
            }
            if (command.allowedAddresses() != null && !addresses(command.allowedAddresses()).isEmpty()) {
                throw StateConflictException.builtinAgent("has no allowed addresses: it reaches Arbitaja inside the server");
            }
        }
        ScoringAgent agent = existing.toBuilder()
            .name(name)
            .enabled(command.enabled() == null ? existing.isEnabled() : command.enabled())
            .allowedAddresses(command.allowedAddresses() == null
                ? existing.getAllowedAddresses() : addresses(command.allowedAddresses()))
            .roundIntervalSeconds(command.roundIntervalSeconds() == null
                ? existing.getRoundIntervalSeconds() : command.roundIntervalSeconds())
            .concurrency(command.concurrency() == null ? existing.getConcurrency() : command.concurrency())
            .build();
        agent.validate();
        if (renamed) {
            assertNotReserved(name);
            UniqueNames.assertFree(setup.findAgents(competitionId), ScoringAgent::getName, ScoringAgent::getId,
                "scoring agent", name, agentId);
            // The account is named after the agent (agent-<competition>-<name>), so it is renamed with it.
            String username = accounts.rename(existing.getUserId(), competitionId, name);
            agent = agent.toBuilder().username(username).build();
        }
        ScoringAgent saved = setup.saveAgent(agent);
        Map<String, Object> details = details(competition, saved);
        if (renamed) {
            details.put("old_agent_name", existing.getName());
        }
        List<Integer> competitorIds = replaceCompetitors(competitionId, saved, command.competitorIds());
        if (command.competitorIds() != null) {
            details.put("competitor_ids", competitorIds);
        }
        audit.record(ScoringAuditAction.SCORING_AGENT_CHANGED, competitionId, details);
        if (saved.isBuiltin()) {
            // Disabled: its key file goes; enabled again: it gets a new key (spec 0042).
            builtinAgent.reconcileAfterCommit();
        }
        return view(saved, competitorIds);
    }

    /** An agent with its keys (never their secrets) and the competitors whose own agent it is. */
    private AgentView view(ScoringAgent agent, List<Integer> competitorIds) {
        return new AgentView(agent, accounts.keysOf(agent.getUserId()).stream()
            .map(key -> new KeyInfo(key.keyId(), key.keyPrefix(), key.createdAt(), key.expiresAt(),
                key.lastUsedAt(), key.revokedAt()))
            .toList(), competitorIds);
    }

    @Override
    @Transactional
    public void makeDefault(@NonNull Integer competitionId, @NonNull Integer agentId) {
        ScoringCompetition competition = rules.competitionForRoutingChange(competitionId);
        ScoringAgent agent = agent(competitionId, agentId);
        setup.setDefaultAgent(competitionId, agentId);
        Map<String, Object> details = details(competition, agent);
        details.put("is_default", true);
        audit.record(ScoringAuditAction.SCORING_AGENT_CHANGED, competitionId, details);
    }

    /**
     * Makes this agent the default of exactly these competitors (null: no change); competitors who had it
     * and aren't listed go back to the competition's default. Returns the competitors it now serves.
     */
    private List<Integer> replaceCompetitors(Integer competitionId, ScoringAgent agent, List<Integer> competitorIds) {
        if (competitorIds == null) {
            return setup.findCompetitorsOfAgent(agent.getId());
        }
        List<Integer> wanted = competitorIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        for (Integer competitorId : wanted) {
            rules.enrolledCompetitor(competitionId, competitorId);
        }
        for (Integer competitorId : setup.findCompetitorsOfAgent(agent.getId())) {
            if (!wanted.contains(competitorId)) {
                setup.saveCompetitorAgent(competitionId, competitorId, null);
            }
        }
        for (Integer competitorId : wanted) {
            setup.saveCompetitorAgent(competitionId, competitorId, agent.getId());
        }
        return wanted;
    }

    @Override
    @Transactional
    public NewKey renewKey(@NonNull Integer competitionId, @NonNull Integer agentId) {
        ScoringCompetition competition = rules.changeableCompetition(competitionId);
        ScoringAgent agent = agent(competitionId, agentId);
        if (agent.isBuiltin()) {
            throw StateConflictException.builtinAgent("manages its key itself");
        }
        AgentAccountPort.Key key = accounts.renewKey(agent.getUserId(), competitionId, keyExpiry(competition));
        Map<String, Object> details = details(competition, agent);
        details.put("key_prefix", key.keyPrefix());
        audit.record(ScoringAuditAction.SCORING_AGENT_KEY_RENEWED, competitionId, details);
        return new NewKey(key.keyId(), key.keyPrefix(), key.secret(), key.expiresAt());
    }

    @Override
    @Transactional
    public void deleteAgent(@NonNull Integer competitionId, @NonNull Integer agentId) {
        ScoringCompetition competition = rules.competitionForRoutingChange(competitionId);
        ScoringAgent agent = agent(competitionId, agentId);
        if (agent.isBuiltin()) {
            throw StateConflictException.builtinAgent("can't be deleted: disable it instead");
        }
        long checks = setup.countChecksOfAgent(agentId);
        List<ScoringAgent> all = setup.findAgents(competitionId);
        if (agentId.equals(AgentRequests.defaultAgentOf(all))) {
            // The built-in agent never takes the default over by itself (decisions/0038.*).
            if (all.stream().anyMatch(other -> !other.isBuiltin() && !other.getId().equals(agentId))) {
                throw EntityInUseException.defaultAgent(agent.getName());
            }
            // The only agent also runs every check that doesn't name an agent.
            checks += setup.findChecks(competitionId).stream()
                .filter(check -> check.getAgentMode() != AgentMode.AGENT).count();
        }
        if (checks > 0) {
            throw EntityInUseException.agentHasChecks(agent.getName(), checks);
        }
        long competitors = setup.countCompetitorsOfAgent(agentId);
        if (competitors > 0) {
            throw EntityInUseException.agentHasCompetitors(agent.getName(), competitors);
        }
        if (setup.agentRecordedScores(agent)) {
            throw EntityInUseException.agentRecordedScores(agent.getName());
        }
        setup.deleteAgent(agentId);
        accounts.delete(agent.getUserId());
        audit.record(ScoringAuditAction.SCORING_AGENT_DELETED, competitionId, details(competition, agent));
    }

    @Override
    @Transactional
    public void setCompetitorAgent(@NonNull Integer competitionId, @NonNull Integer competitorId, Integer agentId) {
        ScoringCompetition competition = rules.competitionForRoutingChange(competitionId);
        rules.enrolledCompetitor(competitionId, competitorId);
        ScoringAgent agent = agentId == null ? null : agent(competitionId, agentId);
        setup.saveCompetitorAgent(competitionId, competitorId, agentId);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("competitor_id", competitorId);
        details.put("agent_id", agentId);
        details.put("agent_name", agent == null ? null : agent.getName());
        audit.record(ScoringAuditAction.COMPETITOR_AGENT_CHANGED, competitionId, details);
    }


    private static void assertNotReserved(String name) {
        if (ScoringAgent.RESERVED_NAME.equals(name)) {
            throw StateConflictException.reservedAgentName(name);
        }
    }

    private ScoringAgent agent(Integer competitionId, Integer agentId) {
        return setup.findAgent(competitionId, agentId)
            .orElseThrow(() -> EntityNotFoundException.agent(competitionId, agentId));
    }

    private static Instant keyExpiry(ScoringCompetition competition) {
        return competition.getEndTime().toInstant().plus(KEY_AFTER_END);
    }

    private static List<String> addresses(List<String> addresses) {
        return addresses == null ? List.of() : addresses.stream()
            .filter(address -> address != null && !address.isBlank())
            .map(String::trim)
            .distinct()
            .toList();
    }

    private static Map<String, Object> details(ScoringCompetition competition, ScoringAgent agent) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("agent_id", agent.getId());
        details.put("agent_name", agent.getName());
        details.put("username", agent.getUsername());
        details.put("enabled", agent.isEnabled());
        details.put("allowed_addresses", agent.getAllowedAddresses());
        details.put("round_interval_seconds", agent.getRoundIntervalSeconds());
        details.put("concurrency", agent.getConcurrency());
        return details;
    }
}
