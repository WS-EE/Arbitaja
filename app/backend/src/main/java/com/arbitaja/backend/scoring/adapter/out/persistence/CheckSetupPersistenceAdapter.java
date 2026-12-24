package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

import com.arbitaja.backend.scoring.core.domain.model.check.CheckScript;
import com.arbitaja.backend.scoring.core.domain.model.check.CompetitorVariables;
import com.arbitaja.backend.scoring.core.domain.model.check.Interpreter;
import com.arbitaja.backend.scoring.core.domain.model.check.MatchRule;
import com.arbitaja.backend.scoring.core.domain.model.check.AgentMode;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.domain.model.check.TargetHost;
import com.arbitaja.backend.scoring.core.domain.model.check.Transport;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static com.arbitaja.backend.common.persistence.NativeValues.bool;
import static com.arbitaja.backend.common.persistence.NativeValues.instant;
import static com.arbitaja.backend.common.persistence.NativeValues.integer;
import static com.arbitaja.backend.common.persistence.NativeValues.text;

/**
 * Agents, target hosts, scripts, checks and competitor variables in native SQL (spec 0023). The tables are
 * small and only this adapter writes them, so plain statements are clearer than entity graphs.
 */
@Component
@RequiredArgsConstructor
public class CheckSetupPersistenceAdapter implements CheckSetupRepositoryPort {

    private static final String AGENT_COLUMNS = """
        a.id, a.competition_id, a.name, a.user_id, u.username, a.enabled, a.allowed_addresses,
        a.round_interval_seconds, a.concurrency, a.last_seen_at, a.agent_version, a.created_at, a.is_default,
        a.builtin
        """;
    private static final String AGENTS = "SELECT " + AGENT_COLUMNS + " FROM scoring_agent a LEFT JOIN \"user\" u ON u.id = a.user_id ";
    private static final String HOSTS = "SELECT id, competition_id, name, address, jump_address FROM scoring_host ";
    private static final String SCRIPTS = "SELECT id, competition_id, name, type, script, sha256 FROM script ";
    private static final String CHECKS = """
        SELECT id, competition_id, criterion_id, agent_id, script_id, target_host_id, transport, match_rule,
               expected_output, timeout_seconds, args, agent_mode FROM scoring_check
        """;

    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;

    // Agents

    @Override
    public List<ScoringAgent> findAgents(@NonNull Integer competitionId) {
        return list(AGENTS + "WHERE a.competition_id = :competitionId ORDER BY a.id",
            Map.of("competitionId", competitionId), this::agent);
    }

    @Override
    public Optional<ScoringAgent> findAgent(@NonNull Integer competitionId, @NonNull Integer agentId) {
        return first(AGENTS + "WHERE a.competition_id = :competitionId AND a.id = :id",
            Map.of("competitionId", competitionId, "id", agentId), this::agent);
    }

    @Override
    public Optional<ScoringAgent> findAgentByUser(@NonNull Integer userId) {
        return first(AGENTS + "WHERE a.user_id = :userId", Map.of("userId", userId), this::agent);
    }

    @Override
    public ScoringAgent saveAgent(@NonNull ScoringAgent agent) {
        String addresses = String.join(",", agent.getAllowedAddresses());
        if (agent.getId() == null) {
            Integer id = integer(entityManager.createNativeQuery("""
                    INSERT INTO scoring_agent (competition_id, name, user_id, enabled, allowed_addresses,
                                               round_interval_seconds, concurrency, created_at, is_default, builtin)
                    VALUES (:competitionId, :name, :userId, :enabled, :addresses, :interval, :concurrency, :createdAt,
                            :isDefault, :builtin)
                    RETURNING id""")
                .setParameter("isDefault", agent.isDefaultAgent())
                .setParameter("builtin", agent.isBuiltin())
                .setParameter("competitionId", agent.getCompetitionId())
                .setParameter("name", agent.getName())
                .setParameter("userId", agent.getUserId())
                .setParameter("enabled", agent.isEnabled())
                .setParameter("addresses", addresses.isEmpty() ? null : addresses)
                .setParameter("interval", agent.getRoundIntervalSeconds())
                .setParameter("concurrency", agent.getConcurrency())
                .setParameter("createdAt", Timestamp.from(agent.getCreatedAt()))
                .getSingleResult());
            return findAgent(agent.getCompetitionId(), id).orElseThrow();
        }
        entityManager.createNativeQuery("""
                UPDATE scoring_agent SET name = :name, enabled = :enabled, allowed_addresses = :addresses,
                       round_interval_seconds = :interval, concurrency = :concurrency
                WHERE id = :id""")
            .setParameter("id", agent.getId())
            .setParameter("name", agent.getName())
            .setParameter("enabled", agent.isEnabled())
            .setParameter("addresses", addresses.isEmpty() ? null : addresses)
            .setParameter("interval", agent.getRoundIntervalSeconds())
            .setParameter("concurrency", agent.getConcurrency())
            .executeUpdate();
        return findAgent(agent.getCompetitionId(), agent.getId()).orElseThrow();
    }

    @Override
    public void setDefaultAgent(@NonNull Integer competitionId, @NonNull Integer agentId) {
        // Two statements, so the partial unique index never sees two defaults.
        entityManager.createNativeQuery("""
                UPDATE scoring_agent SET is_default = false WHERE competition_id = :competitionId AND is_default""")
            .setParameter("competitionId", competitionId)
            .executeUpdate();
        entityManager.createNativeQuery("""
                UPDATE scoring_agent SET is_default = true WHERE competition_id = :competitionId AND id = :id""")
            .setParameter("competitionId", competitionId)
            .setParameter("id", agentId)
            .executeUpdate();
    }

    @Override
    public void deleteAgent(@NonNull Integer agentId) {
        // Runs keep their outcome; they only lose the agent that reported them.
        update("UPDATE scoring_check_run SET agent_id = NULL WHERE agent_id = :id", agentId);
        update("DELETE FROM scoring_agent WHERE id = :id", agentId);
    }

    @Override
    public void touchAgent(@NonNull Integer agentId, @NonNull Instant seenAt, String agentVersion) {
        entityManager.createNativeQuery("""
                UPDATE scoring_agent SET last_seen_at = :seenAt, agent_version = COALESCE(:version, agent_version)
                WHERE id = :id""")
            .setParameter("id", agentId)
            .setParameter("seenAt", Timestamp.from(seenAt))
            .setParameter("version", agentVersion == null ? null : agentVersion.substring(0, Math.min(64, agentVersion.length())))
            .executeUpdate();
    }

    @Override
    public boolean agentRecordedScores(@NonNull ScoringAgent agent) {
        return exists("""
            SELECT 1 FROM scoring_history WHERE added_by_user_id = :id
            UNION ALL SELECT 1 FROM scoring_history_deleted WHERE added_by_user_id = :id""", agent.getUserId());
    }

    @Override
    public long countChecksOfAgent(@NonNull Integer agentId) {
        return count("SELECT COUNT(*) FROM scoring_check WHERE agent_id = :id", agentId);
    }

    // Target hosts

    @Override
    public List<TargetHost> findHosts(@NonNull Integer competitionId) {
        return list(HOSTS + "WHERE competition_id = :competitionId ORDER BY name", Map.of("competitionId", competitionId),
            CheckSetupPersistenceAdapter::host);
    }

    @Override
    public Optional<TargetHost> findHost(@NonNull Integer competitionId, @NonNull Integer hostId) {
        return first(HOSTS + "WHERE competition_id = :competitionId AND id = :id",
            Map.of("competitionId", competitionId, "id", hostId), CheckSetupPersistenceAdapter::host);
    }

    @Override
    public TargetHost saveHost(@NonNull TargetHost host) {
        Query query;
        if (host.getId() == null) {
            query = entityManager.createNativeQuery("""
                    INSERT INTO scoring_host (competition_id, name, address, jump_address)
                    VALUES (:competitionId, :name, :address, :jump) RETURNING id""")
                .setParameter("competitionId", host.getCompetitionId());
        } else {
            query = entityManager.createNativeQuery("""
                    UPDATE scoring_host SET name = :name, address = :address, jump_address = :jump
                    WHERE id = :id RETURNING id""")
                .setParameter("id", host.getId());
        }
        Integer id = integer(query.setParameter("name", host.getName())
            .setParameter("address", host.getAddress())
            .setParameter("jump", blankToNull(host.getJumpAddress()))
            .getSingleResult());
        return findHost(host.getCompetitionId(), id).orElseThrow();
    }

    @Override
    public void deleteHost(@NonNull Integer hostId) {
        // The built-in agent's login for the host goes with it; its secret files with the next reconcile (spec 0042).
        update("DELETE FROM builtin_agent_login WHERE target_host_id = :id", hostId);
        update("DELETE FROM scoring_host WHERE id = :id", hostId);
    }

    @Override
    public long countChecksOfHost(@NonNull Integer hostId) {
        return count("SELECT COUNT(*) FROM scoring_check WHERE target_host_id = :id", hostId);
    }

    @Override
    public boolean hostHasScores(@NonNull Integer hostId) {
        return exists("""
            SELECT 1 FROM scoring_history WHERE scoring_host_id = :id
            UNION ALL SELECT 1 FROM scoring_history_deleted WHERE scoring_host_id = :id""", hostId);
    }

    // Scripts

    @Override
    public List<CheckScript> findScripts(@NonNull Integer competitionId) {
        return list(SCRIPTS + "WHERE competition_id = :competitionId ORDER BY name", Map.of("competitionId", competitionId),
            CheckSetupPersistenceAdapter::script);
    }

    @Override
    public Optional<CheckScript> findScript(@NonNull Integer competitionId, @NonNull Integer scriptId) {
        return first(SCRIPTS + "WHERE competition_id = :competitionId AND id = :id",
            Map.of("competitionId", competitionId, "id", scriptId), CheckSetupPersistenceAdapter::script);
    }

    @Override
    public CheckScript saveScript(@NonNull CheckScript script) {
        Query query;
        if (script.getId() == null) {
            query = entityManager.createNativeQuery("""
                    INSERT INTO script (competition_id, name, type, script, sha256)
                    VALUES (:competitionId, :name, :type, :body, :sha) RETURNING id""")
                .setParameter("competitionId", script.getCompetitionId());
        } else {
            query = entityManager.createNativeQuery("""
                    UPDATE script SET name = :name, type = :type, script = :body, sha256 = :sha
                    WHERE id = :id RETURNING id""")
                .setParameter("id", script.getId());
        }
        Integer id = integer(query.setParameter("name", script.getName())
            .setParameter("type", script.getInterpreter().value())
            .setParameter("body", script.getBody())
            .setParameter("sha", script.getSha256())
            .getSingleResult());
        return findScript(script.getCompetitionId(), id).orElseThrow();
    }

    @Override
    public void deleteScript(@NonNull Integer scriptId) {
        update("DELETE FROM script WHERE id = :id", scriptId);
    }

    @Override
    public long countChecksOfScript(@NonNull Integer scriptId) {
        return count("SELECT COUNT(*) FROM scoring_check WHERE script_id = :id", scriptId);
    }

    // Checks

    @Override
    public Map<Integer, Integer> findCheckCriteria(@NonNull Integer competitionId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT id, criterion_id FROM scoring_check WHERE competition_id = :competitionId""")
            .setParameter("competitionId", competitionId)
            .getResultList();
        Map<Integer, Integer> criteria = new LinkedHashMap<>();
        for (Object result : rows) {
            Object[] row = (Object[]) result;
            criteria.put(integer(row[0]), integer(row[1]));
        }
        return criteria;
    }

    @Override
    public List<ScoringCheck> findChecks(@NonNull Integer competitionId) {
        return list(CHECKS + "WHERE competition_id = :competitionId ORDER BY id", Map.of("competitionId", competitionId),
            CheckSetupPersistenceAdapter::check);
    }

    @Override
    public Optional<ScoringCheck> findCheck(@NonNull Integer competitionId, @NonNull Integer checkId) {
        return first(CHECKS + "WHERE competition_id = :competitionId AND id = :id",
            Map.of("competitionId", competitionId, "id", checkId), CheckSetupPersistenceAdapter::check);
    }

    @Override
    public Optional<ScoringCheck> findCheckOfCriterion(@NonNull Integer competitionId, @NonNull Integer criterionId) {
        return first(CHECKS + "WHERE competition_id = :competitionId AND criterion_id = :criterionId",
            Map.of("competitionId", competitionId, "criterionId", criterionId), CheckSetupPersistenceAdapter::check);
    }

    @Override
    public ScoringCheck saveCheck(@NonNull ScoringCheck check) {
        Query query;
        if (check.getId() == null) {
            query = entityManager.createNativeQuery("""
                    INSERT INTO scoring_check (competition_id, criterion_id, agent_mode, agent_id, script_id, target_host_id,
                                               transport, match_rule, expected_output, timeout_seconds, args)
                    VALUES (:competitionId, :criterionId, :agentMode, CAST(:agentId AS integer), :scriptId,
                            CAST(:hostId AS integer), :transport, :rule, :expected, :timeout, :args)
                    RETURNING id""")
                .setParameter("competitionId", check.getCompetitionId())
                .setParameter("criterionId", check.getCriterionId());
        } else {
            query = entityManager.createNativeQuery("""
                    UPDATE scoring_check SET agent_mode = :agentMode, agent_id = CAST(:agentId AS integer),
                           script_id = :scriptId,
                           target_host_id = CAST(:hostId AS integer), transport = :transport, match_rule = :rule,
                           expected_output = :expected, timeout_seconds = :timeout, args = :args
                    WHERE id = :id RETURNING id""")
                .setParameter("id", check.getId());
        }
        Integer id = integer(query.setParameter("agentMode", check.getAgentMode().value())
            .setParameter("agentId", check.getAgentId())
            .setParameter("scriptId", check.getScriptId())
            .setParameter("hostId", check.getTargetHostId())
            .setParameter("transport", check.getTransport().value())
            .setParameter("rule", check.getMatchRule().value())
            .setParameter("expected", check.getMatchRule().needsExpectedOutput() ? check.getExpectedOutput() : null)
            .setParameter("timeout", check.getTimeoutSeconds())
            .setParameter("args", blankToNull(check.getArgs()))
            .getSingleResult());
        return findCheck(check.getCompetitionId(), id).orElseThrow();
    }

    @Override
    public void deleteCheck(@NonNull Integer checkId) {
        update("DELETE FROM scoring_check_run WHERE check_id = :id", checkId);
        update("DELETE FROM scoring_check WHERE id = :id", checkId);
    }

    @Override
    public boolean checkHasScores(@NonNull Integer checkId) {
        return exists("""
            SELECT 1 FROM scoring_history WHERE scoring_check_id = :id
            UNION ALL SELECT 1 FROM scoring_history_deleted WHERE scoring_check_id = :id""", checkId);
    }

    @Override
    public boolean competitionHasChecks(@NonNull Integer competitionId) {
        return exists("SELECT 1 FROM scoring_check WHERE competition_id = :id", competitionId);
    }

    // Competitor variables

    @Override
    public List<CompetitorVariables> findVariables(@NonNull Integer competitionId) {
        return list("""
                SELECT ccp.competitor_id, ccp.display_name, CAST(cc.variables AS text), cc.agent_id
                FROM competitor_competition cc
                JOIN competition_competitor_person ccp ON ccp.membership_id = cc.id
                WHERE cc.competition_id = :competitionId
                ORDER BY ccp.competitor_id""", Map.of("competitionId", competitionId),
            row -> new CompetitorVariables(integer(row[0]), text(row[1]), variables(text(row[2])), integer(row[3])));
    }

    @Override
    public void saveVariables(@NonNull Integer competitionId, @NonNull Integer competitorId,
                              @NonNull Map<String, String> values) {
        entityManager.createNativeQuery("""
                UPDATE competitor_competition SET variables = CAST(:variables AS jsonb)
                WHERE competition_id = :competitionId AND competitor_id = :competitorId""")
            .setParameter("variables", values.isEmpty() ? null : objectMapper.writeValueAsString(values))
            .setParameter("competitionId", competitionId)
            .setParameter("competitorId", competitorId)
            .executeUpdate();
    }

    @Override
    public Optional<Integer> findCompetitorAgentId(@NonNull Integer competitionId, @NonNull Integer competitorId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT agent_id FROM competitor_competition
                WHERE competition_id = :competitionId AND competitor_id = :competitorId AND agent_id IS NOT NULL""")
            .setParameter("competitionId", competitionId)
            .setParameter("competitorId", competitorId)
            .getResultList();
        return rows.stream().findFirst().map(value -> NativeValues.integer(value));
    }

    @Override
    public List<Membership> findMemberships(@NonNull Integer competitionId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT competitor_id, agent_id FROM competitor_competition WHERE competition_id = :competitionId""")
            .setParameter("competitionId", competitionId)
            .getResultList();
        return rows.stream().map(row -> (Object[]) row)
            .map(row -> new Membership(NativeValues.integer(row[0]), NativeValues.integer(row[1])))
            .toList();
    }

    @Override
    public void saveCompetitorAgent(@NonNull Integer competitionId, @NonNull Integer competitorId, Integer agentId) {
        entityManager.createNativeQuery("""
                UPDATE competitor_competition SET agent_id = CAST(:agentId AS integer)
                WHERE competition_id = :competitionId AND competitor_id = :competitorId""")
            .setParameter("agentId", agentId)
            .setParameter("competitionId", competitionId)
            .setParameter("competitorId", competitorId)
            .executeUpdate();
    }

    @Override
    public List<Integer> findCompetitorsOfAgent(@NonNull Integer agentId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT competitor_id FROM competitor_competition WHERE agent_id = :id ORDER BY competitor_id""")
            .setParameter("id", agentId)
            .getResultList();
        return rows.stream().map(value -> NativeValues.integer(value)).toList();
    }

    @Override
    public long countCompetitorsOfAgent(@NonNull Integer agentId) {
        return count("SELECT COUNT(*) FROM competitor_competition WHERE agent_id = :id", agentId);
    }

    @Override
    public void setAgentScoringClosed(@NonNull Integer competitionId, Instant at, Integer userId) {
        entityManager.flush();
        entityManager.createNativeQuery("""
                UPDATE competition SET agent_scoring_closed_at = CAST(:at AS timestamptz),
                       agent_scoring_closed_by_user_id = CAST(:userId AS integer)
                WHERE id = :id""")
            .setParameter("at", at == null ? null : Timestamp.from(at))
            .setParameter("userId", userId)
            .setParameter("id", competitionId)
            .executeUpdate();
        // the competition lookup is a JPA entity: read it again in this transaction
        entityManager.clear();
    }

    // Mapping

    private ScoringAgent agent(Object[] row) {
        String addresses = text(row[6]);
        return ScoringAgent.builder()
            .id(integer(row[0]))
            .competitionId(integer(row[1]))
            .name(text(row[2]))
            .userId(integer(row[3]))
            .username(text(row[4]))
            .enabled(bool(row[5]))
            .allowedAddresses(addresses == null || addresses.isBlank() ? List.of()
                : Arrays.stream(addresses.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList())
            .roundIntervalSeconds(integer(row[7]))
            .concurrency(integer(row[8]))
            .lastSeenAt(instant(row[9]))
            .agentVersion(text(row[10]))
            .createdAt(instant(row[11]))
            .defaultAgent(bool(row[12]))
            .builtin(bool(row[13]))
            .build();
    }

    private static TargetHost host(Object[] row) {
        return TargetHost.builder()
            .id(integer(row[0]))
            .competitionId(integer(row[1]))
            .name(text(row[2]))
            .address(text(row[3]))
            .jumpAddress(text(row[4]))
            .build();
    }

    private static CheckScript script(Object[] row) {
        return CheckScript.builder()
            .id(integer(row[0]))
            .competitionId(integer(row[1]))
            .name(text(row[2]))
            .interpreter(Interpreter.of(text(row[3])))
            .body(text(row[4]))
            .sha256(text(row[5]))
            .build();
    }

    private static ScoringCheck check(Object[] row) {
        return ScoringCheck.builder()
            .id(integer(row[0]))
            .competitionId(integer(row[1]))
            .criterionId(integer(row[2]))
            .agentId(integer(row[3]))
            .scriptId(integer(row[4]))
            .targetHostId(integer(row[5]))
            .transport(Transport.of(text(row[6])))
            .matchRule(MatchRule.of(text(row[7])))
            .expectedOutput(text(row[8]))
            .timeoutSeconds(integer(row[9]))
            .args(text(row[10]))
            .agentMode(AgentMode.of(text(row[11])))
            .build();
    }

    private Map<String, String> variables(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        Map<String, Object> raw = objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {
        });
        Map<String, String> values = new LinkedHashMap<>();
        raw.forEach((name, value) -> values.put(name, value == null ? "" : value.toString()));
        return values;
    }

    // Helpers

    private <T> List<T> list(String sql, Map<String, Object> parameters, Function<Object[], T> mapper) {
        Query query = entityManager.createNativeQuery(sql);
        parameters.forEach(query::setParameter);
        return ((List<?>) query.getResultList()).stream().map(row -> mapper.apply((Object[]) row)).toList();
    }

    private <T> Optional<T> first(String sql, Map<String, Object> parameters, Function<Object[], T> mapper) {
        return list(sql, parameters, mapper).stream().findFirst();
    }

    private boolean exists(String sql, Integer id) {
        return !entityManager.createNativeQuery(sql).setParameter("id", id).setMaxResults(1).getResultList().isEmpty();
    }

    private long count(String sql, Integer id) {
        return NativeValues.longValue(entityManager.createNativeQuery(sql).setParameter("id", id).getSingleResult());
    }

    private void update(String sql, Integer id) {
        entityManager.createNativeQuery(sql).setParameter("id", id).executeUpdate();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
