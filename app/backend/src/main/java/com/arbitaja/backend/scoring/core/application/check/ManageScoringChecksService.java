package com.arbitaja.backend.scoring.core.application.check;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.exception.DuplicateEntityException;
import com.arbitaja.backend.scoring.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.StateConflictException;
import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckScript;
import com.arbitaja.backend.scoring.core.domain.model.check.CompetitorVariables;
import com.arbitaja.backend.scoring.core.domain.model.check.Interpreter;
import com.arbitaja.backend.scoring.core.domain.model.check.MatchRule;
import com.arbitaja.backend.scoring.core.domain.model.check.Placeholders;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.domain.model.check.AgentMode;
import com.arbitaja.backend.scoring.core.domain.model.check.TargetHost;
import com.arbitaja.backend.scoring.core.domain.model.check.Transport;
import com.arbitaja.backend.scoring.core.port.in.check.ManageScoringChecksUseCase;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Target hosts, scripts, checks and competitor variables (spec 0023). Ids from another competition are not
 * found (404); every change is refused while the competition is archived (409) and audited, scripts with
 * their SHA-256; deletes refuse while something refers to the row (decisions/0024.*).
 */
@Service
@RequiredArgsConstructor
public class ManageScoringChecksService implements ManageScoringChecksUseCase {

    private final ScoreRecordingRules rules;
    private final CheckSetupRepositoryPort setup;
    private final ScoringAuditPort audit;

    // Target hosts

    @Override
    @Transactional(readOnly = true)
    public List<TargetHost> listHosts(@NonNull Integer competitionId) {
        rules.competition(competitionId);
        return setup.findHosts(competitionId);
    }

    @Override
    @Transactional
    public TargetHost createHost(@NonNull Integer competitionId, @NonNull HostCommand command) {
        ScoringCompetition competition = changeable(competitionId);
        TargetHost host = TargetHost.builder()
            .competitionId(competitionId)
            .name(command.name())
            .address(trim(command.address()))
            .jumpAddress(blankToNull(command.jumpAddress()))
            .build();
        host.validate();
        assertHostNameFree(competitionId, host.getName(), null);
        TargetHost saved = setup.saveHost(host);
        audit.record(ScoringAuditAction.TARGET_HOST_CREATED, competitionId, hostDetails(competition, saved));
        return saved;
    }

    @Override
    @Transactional
    public TargetHost updateHost(@NonNull Integer competitionId, @NonNull Integer hostId, @NonNull HostCommand command) {
        ScoringCompetition competition = changeable(competitionId);
        TargetHost existing = host(competitionId, hostId);
        TargetHost host = existing.toBuilder()
            .name(command.name())
            .address(trim(command.address()))
            .jumpAddress(blankToNull(command.jumpAddress()))
            .build();
        host.validate();
        assertHostNameFree(competitionId, host.getName(), hostId);
        TargetHost saved = setup.saveHost(host);
        audit.record(ScoringAuditAction.TARGET_HOST_CHANGED, competitionId, hostDetails(competition, saved));
        return saved;
    }

    @Override
    @Transactional
    public void deleteHost(@NonNull Integer competitionId, @NonNull Integer hostId) {
        ScoringCompetition competition = changeable(competitionId);
        TargetHost host = host(competitionId, hostId);
        long checks = setup.countChecksOfHost(hostId);
        if (checks > 0) {
            throw EntityInUseException.targetHostInUse(host.getName(), checks);
        }
        if (setup.hostHasScores(hostId)) {
            throw EntityInUseException.targetHostHasScores(host.getName());
        }
        setup.deleteHost(hostId);
        audit.record(ScoringAuditAction.TARGET_HOST_DELETED, competitionId, hostDetails(competition, host));
    }

    // Scripts

    @Override
    @Transactional(readOnly = true)
    public List<CheckScript> listScripts(@NonNull Integer competitionId) {
        rules.competition(competitionId);
        return setup.findScripts(competitionId);
    }

    @Override
    @Transactional
    public CheckScript createScript(@NonNull Integer competitionId, @NonNull ScriptCommand command) {
        ScoringCompetition competition = changeable(competitionId);
        CheckScript script = script(CheckScript.builder().competitionId(competitionId), command);
        assertScriptNameFree(competitionId, script.getName(), null);
        CheckScript saved = setup.saveScript(script);
        audit.record(ScoringAuditAction.CHECK_SCRIPT_CREATED, competitionId, scriptDetails(competition, saved));
        return saved;
    }

    @Override
    @Transactional
    public CheckScript updateScript(@NonNull Integer competitionId, @NonNull Integer scriptId,
                                    @NonNull ScriptCommand command) {
        ScoringCompetition competition = changeable(competitionId);
        CheckScript existing = script(competitionId, scriptId);
        CheckScript script = script(existing.toBuilder(), command);
        assertScriptNameFree(competitionId, script.getName(), scriptId);
        CheckScript saved = setup.saveScript(script);
        Map<String, Object> details = scriptDetails(competition, saved);
        details.put("previous_sha256", existing.getSha256());
        audit.record(ScoringAuditAction.CHECK_SCRIPT_CHANGED, competitionId, details);
        return saved;
    }

    @Override
    @Transactional
    public void deleteScript(@NonNull Integer competitionId, @NonNull Integer scriptId) {
        ScoringCompetition competition = changeable(competitionId);
        CheckScript script = script(competitionId, scriptId);
        long checks = setup.countChecksOfScript(scriptId);
        if (checks > 0) {
            throw EntityInUseException.scriptInUse(script.getName(), checks);
        }
        setup.deleteScript(scriptId);
        audit.record(ScoringAuditAction.CHECK_SCRIPT_DELETED, competitionId, scriptDetails(competition, script));
    }

    // Checks

    @Override
    @Transactional(readOnly = true)
    public List<ScoringCheck> listChecks(@NonNull Integer competitionId) {
        rules.competition(competitionId);
        return setup.findChecks(competitionId);
    }

    @Override
    @Transactional
    public ScoringCheck createCheck(@NonNull Integer competitionId, @NonNull CheckCommand command) {
        ScoringCompetition competition = changeable(competitionId);
        ScoringCriterion criterion = checkableCriterion(competitionId, command.criterionId());
        if (setup.findCheckOfCriterion(competitionId, criterion.getId()).isPresent()) {
            throw DuplicateEntityException.checkOfCriterion(criterion.getName());
        }
        ScoringCheck check = check(ScoringCheck.builder().competitionId(competitionId).criterionId(criterion.getId()), competitionId,
            command);
        ScoringCheck saved = setup.saveCheck(check);
        audit.record(ScoringAuditAction.SCORING_CHECK_CREATED, competitionId, checkDetails(competition, criterion, saved));
        return saved;
    }

    @Override
    @Transactional
    public ScoringCheck updateCheck(@NonNull Integer competitionId, @NonNull Integer checkId,
                                    @NonNull CheckCommand command) {
        ScoringCompetition competition = changeable(competitionId);
        ScoringCheck existing = check(competitionId, checkId);
        if (command.criterionId() != null && !command.criterionId().equals(existing.getCriterionId())) {
            throw new ValidationException("criterion_id: a check keeps its criterion; delete it and create another");
        }
        ScoringCriterion criterion = checkableCriterion(competitionId, existing.getCriterionId());
        ScoringCheck saved = setup.saveCheck(check(existing.toBuilder(), competitionId, command));
        audit.record(ScoringAuditAction.SCORING_CHECK_CHANGED, competitionId, checkDetails(competition, criterion, saved));
        return saved;
    }

    @Override
    @Transactional
    public void deleteCheck(@NonNull Integer competitionId, @NonNull Integer checkId) {
        ScoringCompetition competition = changeable(competitionId);
        ScoringCheck check = check(competitionId, checkId);
        ScoringCriterion criterion = rules.criterion(check.getCriterionId()).orElse(null);
        String criterionName = criterion == null ? String.valueOf(check.getCriterionId()) : criterion.getName();
        if (setup.checkHasScores(checkId)) {
            throw EntityInUseException.checkHasScores(criterionName);
        }
        setup.deleteCheck(checkId);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("check_id", checkId);
        details.put("criterion_id", check.getCriterionId());
        details.put("criterion_name", criterionName);
        audit.record(ScoringAuditAction.SCORING_CHECK_DELETED, competitionId, details);
    }

    // Competitor variables

    @Override
    @Transactional(readOnly = true)
    public List<VariablesRow> listVariables(@NonNull Integer competitionId) {
        rules.competition(competitionId);
        List<TargetHost> hosts = setup.findHosts(competitionId);
        List<ScoringCheck> checks = setup.findChecks(competitionId);
        List<VariablesRow> rows = new ArrayList<>();
        for (CompetitorVariables competitor : setup.findVariables(competitionId)) {
            List<String> unfilled = new ArrayList<>();
            for (TargetHost host : hosts) {
                List<String> missing = new ArrayList<>(Placeholders.missing(host.getAddress(), competitor.values()));
                missing.addAll(Placeholders.missing(host.getJumpAddress(), competitor.values()));
                if (!missing.isEmpty()) {
                    unfilled.add("target host " + host.getName() + ": " + String.join(", ", missing.stream().distinct().toList()));
                }
            }
            for (ScoringCheck check : checks) {
                if (check.getMatchRule().needsExpectedOutput()) {
                    var missing = Placeholders.missing(check.getExpectedOutput(), competitor.values());
                    if (!missing.isEmpty()) {
                        unfilled.add("check " + check.getId() + ": " + String.join(", ", missing));
                    }
                }
            }
            rows.add(new VariablesRow(competitor, unfilled));
        }
        return rows;
    }

    @Override
    @Transactional
    public CompetitorVariables setVariables(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                            Map<String, Object> variables) {
        ScoringCompetition competition = changeable(competitionId);
        rules.enrolledCompetitor(competitionId, competitorId);
        Map<String, String> values = CompetitorVariables.normalize(variables);
        setup.saveVariables(competitionId, competitorId, values);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("competitor_id", competitorId);
        details.put("variable_names", List.copyOf(values.keySet()));
        audit.record(ScoringAuditAction.COMPETITOR_VARIABLES_CHANGED, competitionId, details);
        return setup.findVariables(competitionId).stream()
            .filter(row -> row.competitorId().equals(competitorId))
            .findFirst()
            .orElse(new CompetitorVariables(competitorId, null, values, null));
    }

    // Helpers

    private ScoringCompetition changeable(Integer competitionId) {
        ScoringCompetition competition = rules.competition(competitionId);
        if (competition.isArchived()) {
            throw StateConflictException.archived(competition.getName());
        }
        return competition;
    }

    private TargetHost host(Integer competitionId, Integer hostId) {
        return setup.findHost(competitionId, hostId)
            .orElseThrow(() -> EntityNotFoundException.targetHost(competitionId, hostId));
    }

    private CheckScript script(Integer competitionId, Integer scriptId) {
        return setup.findScript(competitionId, scriptId)
            .orElseThrow(() -> EntityNotFoundException.script(competitionId, scriptId));
    }

    private ScoringCheck check(Integer competitionId, Integer checkId) {
        return setup.findCheck(competitionId, checkId)
            .orElseThrow(() -> EntityNotFoundException.check(competitionId, checkId));
    }

    private ScoringCriterion checkableCriterion(Integer competitionId, Integer criterionId) {
        if (criterionId == null) {
            throw new ValidationException("criterion_id: is required");
        }
        ScoringCriterion criterion = rules.linkedCriterion(competitionId, criterionId);
        if (criterion.isManualOnly()) {
            throw new ValidationException("criterion_id: criterion '" + criterion.getName()
                + "' is scored by hand only and can't have a check");
        }
        return criterion;
    }

    private void assertHostNameFree(Integer competitionId, String name, Integer ownId) {
        boolean taken = setup.findHosts(competitionId).stream()
            .anyMatch(other -> other.getName().equals(name) && !Objects.equals(other.getId(), ownId));
        if (taken) {
            throw DuplicateEntityException.named("target host", name);
        }
    }

    private void assertScriptNameFree(Integer competitionId, String name, Integer ownId) {
        boolean taken = setup.findScripts(competitionId).stream()
            .anyMatch(other -> other.getName().equals(name) && !Objects.equals(other.getId(), ownId));
        if (taken) {
            throw DuplicateEntityException.named("script", name);
        }
    }

    private static CheckScript script(CheckScript.CheckScriptBuilder builder, ScriptCommand command) {
        if (command.interpreter() == null) {
            throw new ValidationException("interpreter: is required");
        }
        CheckScript script = builder
            .name(trim(command.name()))
            .interpreter(Interpreter.of(command.interpreter()))
            .body(command.body())
            .build();
        script.validate();
        return script.toBuilder().sha256(CheckScript.sha256Of(script.getBody())).build();
    }

    private ScoringCheck check(ScoringCheck.ScoringCheckBuilder builder, Integer competitionId, CheckCommand command) {
        if (command.scriptId() == null) {
            throw new ValidationException("script_id: is required");
        }
        if (command.transport() == null) {
            throw new ValidationException("transport: is required");
        }
        if (command.matchRule() == null) {
            throw new ValidationException("match_rule: is required");
        }
        script(competitionId, command.scriptId());
        if (command.targetHostId() != null) {
            host(competitionId, command.targetHostId());
        }
        if (command.agentId() != null && setup.findAgent(competitionId, command.agentId()).isEmpty()) {
            throw EntityNotFoundException.agent(competitionId, command.agentId());
        }
        MatchRule rule = MatchRule.of(command.matchRule());
        AgentMode mode = command.agentMode() != null ? AgentMode.of(command.agentMode())
            : command.agentId() != null ? AgentMode.AGENT : AgentMode.COMPETITOR_DEFAULT;
        ScoringCheck check = builder
            .agentMode(mode)
            .agentId(command.agentId())
            .scriptId(command.scriptId())
            .targetHostId(command.targetHostId())
            .transport(Transport.of(command.transport()))
            .matchRule(rule)
            .expectedOutput(rule.needsExpectedOutput() ? command.expectedOutput() : null)
            .timeoutSeconds(command.timeoutSeconds() == null ? ScoringCheck.DEFAULT_TIMEOUT_SECONDS : command.timeoutSeconds())
            .args(blankToNull(command.args()))
            .build();
        check.validate();
        return check;
    }

    private static Map<String, Object> hostDetails(ScoringCompetition competition, TargetHost host) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("target_host_id", host.getId());
        details.put("name", host.getName());
        details.put("address", host.getAddress());
        details.put("jump_address", host.getJumpAddress());
        return details;
    }

    private static Map<String, Object> scriptDetails(ScoringCompetition competition, CheckScript script) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("script_id", script.getId());
        details.put("name", script.getName());
        details.put("interpreter", script.getInterpreter().value());
        details.put("sha256", script.getSha256());
        return details;
    }

    private Map<String, Object> checkDetails(ScoringCompetition competition, ScoringCriterion criterion,
                                             ScoringCheck check) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("check_id", check.getId());
        details.put("criterion_id", criterion.getId());
        details.put("criterion_name", criterion.getName());
        details.put("agent_mode", check.getAgentMode().value());
        details.put("agent_id", check.getAgentId());
        details.put("script_id", check.getScriptId());
        setup.findScript(competition.getId(), check.getScriptId())
            .ifPresent(script -> details.put("script_sha256", script.getSha256()));
        details.put("target_host_id", check.getTargetHostId());
        details.put("transport", check.getTransport().value());
        details.put("match_rule", check.getMatchRule().value());
        details.put("expected_output", check.getExpectedOutput());
        details.put("timeout_seconds", check.getTimeoutSeconds());
        details.put("args", check.getArgs());
        return details;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
