package com.arbitaja.backend.scoring.core.application.builtin;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinAgentProperties;
import com.arbitaja.backend.scoring.core.port.in.builtin.MaintainBuiltinAgentUseCase;
import com.arbitaja.backend.scoring.core.port.out.agent.AgentAccountPort;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentFilesPort;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentFilesPort.Area;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort.BuiltinAgentRef;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort.ForgottenKey;
import lombok.NonNull;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Keeps the Server Built-in Agent's accounts, keys and files in step with the database (spec 0042): at
 * start-up, every 5 minutes, and after every change that concerns it. Each competition's account and key are
 * made in their own transaction, so one that fails doesn't stop the others; files are written only after the
 * transaction that wrote what they show has committed, and a failed write is fixed by the next run.
 */
@Component
@Log4j2
public class BuiltinAgentMaintenance implements MaintainBuiltinAgentUseCase {

    /** A secret file nothing refers to waits this long, so a request that wrote it can still commit. */
    static final Duration ORPHAN_SECRET_AGE = Duration.ofMinutes(10);
    /** A key is renewed only when the renewal would last at least this much longer. */
    static final Duration RENEWAL_GAIN = Duration.ofDays(1);
    private static final Object AFTER_COMMIT = new Object();
    private static final String FORGOTTEN_AT = "# forgotten at ";
    private static final String LEGACY_FORGOTTEN_UP_TO = "# forgotten up to ";

    private final BuiltinAgentProperties properties;
    private final BuiltinAgentRepositoryPort repository;
    private final BuiltinAgentFilesPort files;
    private final BuiltinAgentAccounts accounts;
    private final AgentAccountPort accountPort;
    private final ScoreRecordingRules rules;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final TransactionTemplate readOnly;

    public BuiltinAgentMaintenance(BuiltinAgentProperties properties, BuiltinAgentRepositoryPort repository,
                                   BuiltinAgentFilesPort files, BuiltinAgentAccounts accounts,
                                   AgentAccountPort accountPort, ScoreRecordingRules rules, Clock clock,
                                   PlatformTransactionManager transactionManager) {
        this.properties = properties;
        this.repository = repository;
        this.files = files;
        this.accounts = accounts;
        this.accountPort = accountPort;
        this.rules = rules;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        this.readOnly.setReadOnly(true);
    }

    public boolean enabled() {
        return properties.enabled();
    }

    @Override
    public void ensureFor(@NonNull Integer competitionId) {
        if (!properties.enabled()) {
            return;
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("ensureFor runs in the transaction that creates the competition");
        }
        ScoringCompetition competition = rules.competition(competitionId);
        BuiltinAgentAccounts.Created created = accounts.create(competition);
        afterCommit(() -> writeKey(competitionId, created.keySecret()));
        reconcileAfterCommit();
    }

    /** Runs a reconcile once the current transaction commits, at most once per transaction. */
    public void reconcileAfterCommit() {
        if (!properties.enabled()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            reconcile();
            return;
        }
        if (TransactionSynchronizationManager.hasResource(AFTER_COMMIT)) {
            return;
        }
        TransactionSynchronizationManager.bindResource(AFTER_COMMIT, Boolean.TRUE);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                TransactionSynchronizationManager.unbindResourceIfPossible(AFTER_COMMIT);
                if (status == STATUS_COMMITTED) {
                    try {
                        reconcile();
                    } catch (RuntimeException e) {
                        log.error("Built-in agent: reconcile after a change failed; the next scheduled run retries", e);
                    }
                }
            }
        });
    }

    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    @Override
    public synchronized void reconcile() {
        if (!properties.enabled()) {
            return;
        }
        for (Integer competitionId : readOnly.execute(status -> repository.findLiveCompetitionsWithoutBuiltin())) {
            try {
                BuiltinAgentAccounts.Created created = transaction.execute(status ->
                    accounts.create(rules.competition(competitionId)));
                writeKey(competitionId, created.keySecret());
                log.info("Built-in agent: added to competition {}", competitionId);
            } catch (RuntimeException e) {
                log.error("Built-in agent: couldn't add it to competition {}", competitionId, e);
            }
        }
        Instant now = Instant.now(clock);
        for (BuiltinAgentRef ref : readOnly.execute(status -> repository.findBuiltinAgents())) {
            if (!ref.live() || !ref.enabled()) {
                continue;
            }
            try {
                renewIfNeeded(ref, now);
            } catch (RuntimeException e) {
                log.error("Built-in agent: couldn't renew the key of competition {}", ref.competitionId(), e);
            }
        }
        try {
            transaction.execute(status -> {
                pruneForgottenKeys();
                return null;
            });
            readOnly.execute(status -> {
                syncFiles();
                return null;
            });
        } catch (RuntimeException e) {
            log.error("Built-in agent: couldn't write its files; the next run retries", e);
        }
    }

    /**
     * A key file that is missing, isn't an active key of the agent's account, or whose key expires within the
     * warning period gets a new key, unless the renewal wouldn't last longer (keys end 7 days after the end time).
     */
    private void renewIfNeeded(BuiltinAgentRef ref, Instant now) {
        Instant wanted = BuiltinAgentAccounts.keyExpiry(ref.endTime());
        if (!wanted.isAfter(now)) {
            return; // like a registered agent's key: it ends a week after the competition
        }
        Optional<String> key = files.read(Area.KEYS, keyFile(ref.competitionId()))
            .map(bytes -> new String(bytes, StandardCharsets.UTF_8).strip())
            .filter(text -> !text.isEmpty());
        Optional<Instant> expiry = key.flatMap(secret -> accountPort.activeKeyExpiry(ref.userId(), secret));
        boolean renew = expiry.isEmpty() || (expiry.get().isBefore(now.plus(Duration.ofDays(properties.keyWarningDays())))
            && wanted.isAfter(expiry.get().plus(RENEWAL_GAIN)));
        if (!renew) {
            return;
        }
        AgentAccountPort.Key renewed = transaction.execute(status -> accounts.renew(ref.competitionId(),
            ref.competitionName(), ref.agentId(), ref.userId(), ref.endTime(), expiry.isEmpty()));
        writeKey(ref.competitionId(), renewed.secret());
        log.info("Built-in agent: new key for competition {} ({})", ref.competitionId(),
            expiry.isEmpty() ? "the key file was missing or not active" : "the key expires soon");
    }

    private void writeKey(Integer competitionId, String secret) {
        files.write(Area.KEYS, keyFile(competitionId), (secret + "\n").getBytes(StandardCharsets.UTF_8));
    }

    static String keyFile(Integer competitionId) {
        return competitionId + ".key";
    }

    static String hostKeysFile(Integer competitionId) {
        return "known_hosts-" + competitionId;
    }

    /** A new request can arrive before the previous acknowledgement is read. Prune each request separately. */
    private void pruneForgottenKeys() {
        repository.findAllForgottenKeys().stream()
            .collect(Collectors.groupingBy(ForgottenKey::competitionId))
            .forEach((competitionId, entries) -> acknowledged(files, competitionId, entries)
                .forEach(repository::deleteForgottenKey));
    }

    /** Each request has its own timestamp. Older agents still recognise the two-column key lines. */
    static byte[] forgetContent(List<ForgottenKey> entries) {
        StringBuilder out = new StringBuilder();
        entries.forEach(entry -> out.append(FORGOTTEN_AT).append(entry.forgottenAt()).append('\n')
            .append(entry.hostName()).append(' ').append(entry.fingerprint()).append('\n'));
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    static Set<ForgottenKey> acknowledged(BuiltinAgentFilesPort files, Integer competitionId, List<ForgottenKey> entries) {
        String applied = files.read(Area.STATE, "forget-applied-" + competitionId)
            .map(bytes -> new String(bytes, StandardCharsets.UTF_8)).orElse("");
        // Before per-key timestamps the first comment gave the latest request time for the whole list.
        boolean legacy = applied.startsWith(LEGACY_FORGOTTEN_UP_TO);
        String prefix = legacy ? LEGACY_FORGOTTEN_UP_TO : FORGOTTEN_AT;
        Map<String, Instant> times = new HashMap<>();
        Instant at = null;
        for (String line : applied.split("\n")) {
            if (line.startsWith(prefix)) {
                try {
                    at = Instant.parse(line.substring(prefix.length()));
                } catch (DateTimeParseException e) {
                    at = null;
                }
            } else if (at != null) {
                times.put(line, at);
                if (!legacy) {
                    at = null;
                }
            }
        }
        return entries.stream().filter(entry -> {
            Instant time = times.get(entry.hostName() + " " + entry.fingerprint());
            return time != null && (legacy ? !entry.forgottenAt().isAfter(time) : entry.forgottenAt().equals(time));
        }).collect(Collectors.toSet());
    }

    /** Writes the configuration, the host key and forget files, and removes files nothing refers to. */
    private void syncFiles() {
        List<BuiltinAgentRef> agents = repository.findBuiltinAgents();
        Set<Integer> live = agents.stream().filter(BuiltinAgentRef::live).map(BuiltinAgentRef::competitionId)
            .collect(Collectors.toSet());
        Set<Integer> served = agents.stream().filter(a -> a.live() && a.enabled()).map(BuiltinAgentRef::competitionId)
            .collect(Collectors.toSet());
        Set<Integer> allowed = repository.findCompetitionsUsingServerLogins();
        Function<Integer, BuiltinAgentRepositoryPort.CompetitionSettings> settings = id -> {
            BuiltinAgentRepositoryPort.CompetitionSettings own = repository.findCompetitionSettings(id);
            return new BuiltinAgentRepositoryPort.CompetitionSettings(allowed.contains(id), own.hostKeyChecking());
        };
        files.writeConfig(BuiltinAgentConfig.render(properties, files, repository.findServerSettings().hostKeyChecking(),
            served, settings, repository.findAllLogins()));

        Set<String> keyFiles = served.stream().map(BuiltinAgentMaintenance::keyFile).collect(Collectors.toSet());
        for (String name : files.list(Area.KEYS)) {
            if (!keyFiles.contains(name)) {
                files.delete(Area.KEYS, name);
                log.info("Built-in agent: removed the key file {}", name);
            }
        }

        Map<Integer, List<String>> trusted = repository.findAllTrustedKeys().stream()
            .filter(k -> live.contains(k.competitionId()))
            .collect(Collectors.groupingBy(BuiltinAgentRepositoryPort.TrustedKey::competitionId,
                Collectors.mapping(k -> k.key().line(), Collectors.toList())));
        replaceAll(Area.TRUSTED, trusted, BuiltinAgentMaintenance::hostKeysFile);
        Map<Integer, byte[]> forget = repository.findAllForgottenKeys().stream()
            .filter(k -> live.contains(k.competitionId()))
            .collect(Collectors.groupingBy(ForgottenKey::competitionId))
            .entrySet().stream()
            .collect(Collectors.toMap(Map.Entry::getKey, e -> forgetContent(e.getValue())));
        replaceAllBytes(Area.FORGET, forget, String::valueOf);

        Set<String> referenced = repository.findSecretFiles();
        Instant cutoff = Instant.now(clock).minus(ORPHAN_SECRET_AGE);
        for (String name : files.list(Area.SECRETS)) {
            if (!referenced.contains(name) && files.modifiedAt(Area.SECRETS, name).map(at -> at.isBefore(cutoff)).orElse(true)) {
                files.delete(Area.SECRETS, name);
            }
        }
    }

    /** Writes one file per competition with lines, and deletes every other file of the area. */
    private void replaceAll(Area area, Map<Integer, List<String>> lines, Function<Integer, String> name) {
        Map<Integer, byte[]> contents = new HashMap<>();
        lines.forEach((id, content) -> contents.put(id, (String.join("\n", content) + "\n").getBytes(StandardCharsets.UTF_8)));
        replaceAllBytes(area, contents, name);
    }

    private void replaceAllBytes(Area area, Map<Integer, byte[]> contents, Function<Integer, String> name) {
        Set<String> wanted = new HashSet<>();
        contents.forEach((id, bytes) -> {
            String file = name.apply(id);
            wanted.add(file);
            boolean same = files.read(area, file).map(old -> Arrays.equals(old, bytes)).orElse(false);
            if (!same) {
                files.write(area, file, bytes);
            }
        });
        for (String file : files.list(area)) {
            if (!wanted.contains(file)) {
                files.delete(area, file);
            }
        }
    }
}
