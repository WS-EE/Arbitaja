package com.arbitaja.backend.scoring.core.application.builtin;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.application.history.ScoringUsers;
import com.arbitaja.backend.scoring.core.domain.enums.ScoringAuditAction;
import com.arbitaja.backend.scoring.core.domain.exception.DuplicateEntityException;
import com.arbitaja.backend.scoring.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinLogin;
import com.arbitaja.backend.scoring.core.domain.model.builtin.EffectiveLogin;
import com.arbitaja.backend.scoring.core.domain.model.builtin.HostKeyChecking;
import com.arbitaja.backend.scoring.core.domain.model.builtin.SecretKind;
import com.arbitaja.backend.scoring.core.domain.model.builtin.SshHostKey;
import com.arbitaja.backend.scoring.core.domain.model.check.TargetHost;
import com.arbitaja.backend.scoring.core.port.in.builtin.ManageBuiltinAgentUseCase;
import com.arbitaja.backend.scoring.core.port.out.audit.ScoringAuditPort;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentFilesPort;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort.BuiltinAgentRef;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort.ForgottenKey;
import com.arbitaja.backend.scoring.core.port.out.check.CheckSetupRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The Server Built-in Agent's settings from the browser (spec 0042, decisions/0037.*). A secret is checked,
 * written straight to the agent's volume under a generated name, and only its fingerprint and who set it when
 * go to the database and the audit; it is never returned or logged. Every change runs a reconcile after the
 * commit, which writes the configuration the agent reloads.
 */
@Service
@RequiredArgsConstructor
@Log4j2
public class BuiltinAgentService implements ManageBuiltinAgentUseCase {

    private static final Pattern SSH_USER = Pattern.compile("[^\\s:@/\\\\]{1,64}");

    private final BuiltinAgentMaintenance maintenance;
    private final BuiltinAgentRepositoryPort repository;
    private final BuiltinAgentFilesPort files;
    private final CheckSetupRepositoryPort setup;
    private final ScoreRecordingRules rules;
    private final ScoringUserLookupPort users;
    private final ScoringAuditPort audit;
    private final Clock clock;

    // The server's settings (MANAGE_BUILTIN_AGENT)

    @Override
    @Transactional(readOnly = true)
    public ServerView getServer() {
        assertEnabled();
        List<BuiltinAgentRef> agents = repository.findBuiltinAgents();
        BuiltinAgentRef latest = agents.stream().filter(a -> a.lastSeenAt() != null)
            .max(Comparator.comparing(BuiltinAgentRef::lastSeenAt)).orElse(null);
        AgentStatus status = new AgentStatus(latest == null ? null : latest.lastSeenAt(),
            latest == null ? null : latest.agentVersion(),
            (int) agents.stream().filter(BuiltinAgentRef::live).count(),
            (int) agents.stream().filter(a -> a.live() && a.enabled()).count());
        return new ServerView(repository.findServerSettings(), repository.findLogins(null),
            repository.findCompetitionChoices(), status);
    }

    @Override
    @Transactional
    public ServerView updateServer(@NonNull ServerCommand command, @NonNull String actorUsername) {
        assertEnabled();
        HostKeyChecking mode = HostKeyChecking.of(command.hostKeyChecking());
        if (mode == null) {
            throw new ValidationException("host_key_checking: must be strict, accept-new or off");
        }
        Integer actor = ScoringUsers.idOf(users, actorUsername);
        repository.saveServerSettings(mode, Instant.now(clock), actor);
        saveLogin(null, settings(command.defaultLogin(), false), false);
        saveLogin(null, settings(command.defaultJumpLogin(), true), true);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("scope", "server");
        details.put("host_key_checking", mode.value());
        details.put("default_user", command.defaultLogin() == null ? null : blankToNull(command.defaultLogin().user()));
        details.put("default_jump_user", command.defaultJumpLogin() == null ? null : blankToNull(command.defaultJumpLogin().user()));
        audit.record(ScoringAuditAction.BUILTIN_AGENT_SETTINGS_CHANGED, null, details);
        maintenance.reconcileAfterCommit();
        return getServer();
    }

    @Override
    @Transactional
    public void setServerSecret(@NonNull SecretCommand command, @NonNull String actorUsername) {
        assertEnabled();
        if (command.targetHostId() != null) {
            throw new ValidationException("host_id: the server has default logins only");
        }
        setSecret(null, null, command, actorUsername);
    }

    @Override
    @Transactional
    public void removeServerSecret(boolean jump, @NonNull SecretKind kind) {
        assertEnabled();
        removeSecret(null, null, jump, kind);
    }

    @Override
    @Transactional
    public void setUseServerLogins(@NonNull Integer competitionId, boolean useServerLogins) {
        assertEnabled();
        ScoringCompetition competition = rules.changeableCompetition(competitionId);
        repository.saveUseServerLogins(competitionId, useServerLogins);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("use_server_logins", useServerLogins);
        audit.record(ScoringAuditAction.BUILTIN_AGENT_SETTINGS_CHANGED, competitionId, details);
        maintenance.reconcileAfterCommit();
    }

    // A competition's settings (MANAGE_SCORING_AGENTS there)

    @Override
    @Transactional(readOnly = true)
    public CompetitionView getCompetition(@NonNull Integer competitionId) {
        builtinAgentOf(competitionId);
        BuiltinAgentRepositoryPort.CompetitionSettings own = repository.findCompetitionSettings(competitionId);
        boolean allowed = repository.findCompetitionsUsingServerLogins().contains(competitionId);
        List<BuiltinLogin> logins = repository.findLogins(competitionId);
        List<BuiltinLogin> server = allowed ? repository.findLogins(null) : List.of();
        List<HostView> hosts = setup.findHosts(competitionId).stream()
            .sorted(Comparator.comparing(TargetHost::getName))
            .map(host -> new HostView(host.getId(), host.getName(),
                host.getJumpAddress() != null && !host.getJumpAddress().isBlank(),
                EffectiveLogin.merge(find(server, null, false), find(logins, null, false), find(logins, host.getId(), false)),
                EffectiveLogin.merge(find(server, null, true), find(logins, null, true), find(logins, host.getId(), true))))
            .toList();
        return new CompetitionView(allowed, own.hostKeyChecking(), repository.findServerSettings().hostKeyChecking(),
            logins, hosts);
    }

    @Override
    @Transactional
    public CompetitionView updateCompetition(@NonNull Integer competitionId, @NonNull CompetitionCommand command) {
        ScoringCompetition competition = changeable(competitionId);
        HostKeyChecking mode = HostKeyChecking.ofCompetition(command.hostKeyChecking());
        repository.saveHostKeyChecking(competitionId, mode);
        List<LoginSettings> wanted = command.logins() == null ? List.of() : command.logins();
        Set<Integer> hostIds = setup.findHosts(competitionId).stream().map(TargetHost::getId).collect(Collectors.toSet());
        Set<String> seen = new HashSet<>();
        for (LoginSettings login : wanted) {
            if (login.targetHostId() != null && !hostIds.contains(login.targetHostId())) {
                throw new EntityNotFoundException("Target host " + login.targetHostId() + " not found in competition " + competitionId);
            }
            if (!seen.add(login.targetHostId() + "/" + login.jump())) {
                throw new ValidationException("logins: each login once");
            }
            saveLogin(competitionId, settings(login, login.jump()), login.jump());
        }
        // Logins left out lose their user and port; their secrets stay until removed.
        for (BuiltinLogin existing : repository.findLogins(competitionId)) {
            if (!seen.contains(existing.getTargetHostId() + "/" + existing.isJump())) {
                saveLogin(competitionId, new LoginSettings(existing.getTargetHostId(), existing.isJump(), null, null),
                    existing.isJump());
            }
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("host_key_checking", mode == null ? null : mode.value());
        details.put("logins", wanted.stream().map(l -> {
            Map<String, Object> login = new LinkedHashMap<>();
            login.put("host_id", l.targetHostId());
            login.put("jump", l.jump());
            login.put("user", blankToNull(l.user()));
            login.put("port", l.port());
            return login;
        }).toList());
        audit.record(ScoringAuditAction.BUILTIN_AGENT_LOGIN_CHANGED, competitionId, details);
        maintenance.reconcileAfterCommit();
        return getCompetition(competitionId);
    }

    @Override
    @Transactional
    public void setCompetitionSecret(@NonNull Integer competitionId, @NonNull SecretCommand command,
                                     @NonNull String actorUsername) {
        ScoringCompetition competition = changeable(competitionId);
        String hostName = hostName(competitionId, command.targetHostId());
        setSecret(competition, hostName, command, actorUsername);
    }

    @Override
    @Transactional
    public void removeCompetitionSecret(@NonNull Integer competitionId, Integer targetHostId, boolean jump,
                                        @NonNull SecretKind kind) {
        ScoringCompetition competition = changeable(competitionId);
        hostName(competitionId, targetHostId);
        removeSecret(competition, targetHostId, jump, kind);
    }

    @Override
    @Transactional(readOnly = true)
    public HostKeysView getHostKeys(@NonNull Integer competitionId) {
        builtinAgentOf(competitionId);
        // Forgotten keys stay hidden until the agent has applied the forget list; one learned again after that shows.
        List<ForgottenKey> entries = repository.findForgottenKeys(competitionId);
        Set<ForgottenKey> applied = BuiltinAgentMaintenance.acknowledged(files, competitionId, entries);
        Set<String> forgotten = entries.stream().filter(k -> !applied.contains(k))
            .map(k -> k.hostName() + " " + k.fingerprint()).collect(Collectors.toSet());
        List<LearnedKey> learned = LearnedHostKeys.read(files, competitionId).stream()
            .filter(k -> !forgotten.contains(k.hostName() + " " + k.fingerprint()))
            .toList();
        return new HostKeysView(repository.findTrustedKeys(competitionId), learned);
    }

    @Override
    @Transactional
    public BuiltinAgentRepositoryPort.TrustedKey addHostKey(@NonNull Integer competitionId, @NonNull String hostName,
                                                           @NonNull String key, @NonNull String actorUsername) {
        ScoringCompetition competition = changeable(competitionId);
        SshHostKey parsed = SshHostKey.parse(hostName, key);
        boolean exists = repository.findTrustedKeys(competitionId).stream()
            .anyMatch(k -> k.key().hostName().equals(parsed.hostName()) && k.key().fingerprint().equals(parsed.fingerprint()));
        if (exists) {
            throw new DuplicateEntityException(
                "This key is already listed for " + parsed.hostName());
        }
        BuiltinAgentRepositoryPort.TrustedKey saved = repository.addTrustedKey(competitionId, parsed, Instant.now(clock),
            ScoringUsers.idOf(users, actorUsername));
        audit.record(ScoringAuditAction.BUILTIN_AGENT_HOST_KEY_ADDED, competitionId,
            hostKeyDetails(competition, parsed.hostName(), parsed.fingerprint(), "entered"));
        maintenance.reconcileAfterCommit();
        return saved;
    }

    @Override
    @Transactional
    public void removeHostKey(@NonNull Integer competitionId, @NonNull String hostName, @NonNull String fingerprint,
                              @NonNull String actorUsername) {
        ScoringCompetition competition = changeable(competitionId);
        var trusted = repository.findTrustedKeys(competitionId).stream()
            .filter(k -> k.key().hostName().equals(hostName) && k.key().fingerprint().equals(fingerprint))
            .findFirst();
        if (trusted.isPresent()) {
            repository.deleteTrustedKey(trusted.get().id());
            audit.record(ScoringAuditAction.BUILTIN_AGENT_HOST_KEY_REMOVED, competitionId,
                hostKeyDetails(competition, hostName, fingerprint, "entered"));
        } else {
            boolean learned = LearnedHostKeys.read(files, competitionId).stream()
                .anyMatch(k -> k.hostName().equals(hostName) && k.fingerprint().equals(fingerprint));
            if (!learned) {
                throw new EntityNotFoundException("No host key " + fingerprint + " for " + hostName);
            }
            repository.addForgottenKey(competitionId, hostName, fingerprint, Instant.now(clock),
                ScoringUsers.idOf(users, actorUsername));
            audit.record(ScoringAuditAction.BUILTIN_AGENT_HOST_KEY_REMOVED, competitionId,
                hostKeyDetails(competition, hostName, fingerprint, "learned, forgotten"));
        }
        maintenance.reconcileAfterCommit();
    }

    // Helpers

    private void assertEnabled() {
        if (!maintenance.enabled()) {
            throw EntityNotFoundException.builtinAgentOff();
        }
    }

    /** The competition's built-in agent: the setting is on and the competition has one. */
    private BuiltinAgentRef builtinAgentOf(Integer competitionId) {
        assertEnabled();
        rules.competition(competitionId);
        return repository.findBuiltinAgent(competitionId)
            .orElseThrow(() -> EntityNotFoundException.builtinAgentOf(competitionId));
    }

    /** As {@link #builtinAgentOf}, and the competition isn't archived (409). */
    private ScoringCompetition changeable(Integer competitionId) {
        assertEnabled();
        ScoringCompetition competition = rules.changeableCompetition(competitionId);
        builtinAgentOf(competitionId);
        return competition;
    }

    private String hostName(Integer competitionId, Integer targetHostId) {
        if (targetHostId == null) {
            return null;
        }
        return setup.findHost(competitionId, targetHostId).map(TargetHost::getName)
            .orElseThrow(() -> new EntityNotFoundException("Target host " + targetHostId + " not found in competition " + competitionId));
    }

    private static LoginSettings settings(LoginSettings login, boolean jump) {
        return login == null ? new LoginSettings(null, jump, null, null) : login;
    }

    /** Saves the user and port, or removes the login when nothing is left in it. */
    private void saveLogin(Integer competitionId, LoginSettings login, boolean jump) {
        String user = blankToNull(login.user());
        if (user != null && !SSH_USER.matcher(user).matches()) {
            throw new ValidationException("user: 1 to 64 characters, without spaces, ':', '@', '/' or '\\'");
        }
        if (login.port() != null && (login.port() < 1 || login.port() > 65535)) {
            throw new ValidationException("port: between 1 and 65535");
        }
        BuiltinLogin saved = repository.saveLogin(competitionId, login.targetHostId(), jump, user, login.port());
        if (saved.isEmpty()) {
            repository.deleteLogin(saved.getId());
        }
    }

    private void setSecret(ScoringCompetition competition, String hostName, SecretCommand command, String actorUsername) {
        Integer competitionId = competition == null ? null : competition.getId();
        String fingerprint = command.kind().check(command.value());
        Integer actor = ScoringUsers.idOf(users, actorUsername);
        BuiltinLogin login = repository.findLogin(competitionId, command.targetHostId(), command.jump())
            .orElseGet(() -> repository.saveLogin(competitionId, command.targetHostId(), command.jump(), null, null));
        // A new name every time: the old file stays until reconcile finds nothing refers to it, so a rollback
        // here never leaves a login pointing at a missing or changed file.
        String fileName = (competitionId == null ? "server" : "c" + competitionId) + "-"
            + (command.kind() == SecretKind.PRIVATE_KEY ? "key" : "password") + "-" + UUID.randomUUID();
        String content = command.kind() == SecretKind.PRIVATE_KEY
            ? command.value().replace("\r\n", "\n").strip() + "\n"
            : command.value();
        files.write(BuiltinAgentFilesPort.Area.SECRETS, fileName, content.getBytes(StandardCharsets.UTF_8));
        repository.saveSecret(login.getId(), command.kind(), fileName, fingerprint, Instant.now(clock), actor);
        Map<String, Object> details = secretDetails(competition, hostName, command.jump(), command.kind());
        details.put("fingerprint", fingerprint);
        audit.record(ScoringAuditAction.BUILTIN_AGENT_SECRET_SET, competitionId, details);
        log.info("Built-in agent: {} set for {} {}{}", command.kind().value(),
            competitionId == null ? "the server" : "competition " + competitionId,
            hostName == null ? "default" : "host " + hostName, command.jump() ? " (jump)" : "");
        maintenance.reconcileAfterCommit();
    }

    private void removeSecret(ScoringCompetition competition, Integer targetHostId, boolean jump, SecretKind kind) {
        Integer competitionId = competition == null ? null : competition.getId();
        BuiltinLogin login = repository.findLogin(competitionId, targetHostId, jump)
            .filter(l -> kind == SecretKind.PRIVATE_KEY ? l.hasKey() : l.hasPassword())
            .orElseThrow(() -> new EntityNotFoundException("No " + kind.value().replace('_', ' ') + " is set for this login"));
        repository.saveSecret(login.getId(), kind, null, null, null, null);
        BuiltinLogin after = repository.findLogin(competitionId, targetHostId, jump).orElseThrow();
        if (after.isEmpty()) {
            repository.deleteLogin(after.getId());
        }
        Map<String, Object> details = secretDetails(competition, login.getTargetHostName(), jump, kind);
        details.put("fingerprint", kind == SecretKind.PRIVATE_KEY ? login.getKeyFingerprint() : null);
        audit.record(ScoringAuditAction.BUILTIN_AGENT_SECRET_REMOVED, competitionId, details);
        maintenance.reconcileAfterCommit();
    }

    private static Map<String, Object> secretDetails(ScoringCompetition competition, String hostName, boolean jump,
                                                     SecretKind kind) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("scope", competition == null ? "server" : "competition");
        if (competition != null) {
            details.put("competition_name", competition.getName());
        }
        details.put("login", hostName == null ? "default" : hostName);
        details.put("jump", jump);
        details.put("kind", kind.value());
        return details;
    }

    private static Map<String, Object> hostKeyDetails(ScoringCompetition competition, String hostName,
                                                      String fingerprint, String source) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("competition_name", competition.getName());
        details.put("host_name", hostName);
        details.put("fingerprint", fingerprint);
        details.put("source", source);
        return details;
    }

    private static BuiltinLogin find(List<BuiltinLogin> logins, Integer targetHostId, boolean jump) {
        return logins.stream().filter(l -> Objects.equals(l.getTargetHostId(), targetHostId) && l.isJump() == jump)
            .findFirst().orElse(null);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
