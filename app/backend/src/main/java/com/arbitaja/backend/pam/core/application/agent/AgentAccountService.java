package com.arbitaja.backend.pam.core.application.agent;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.application.sod.SeparationOfDuties;
import com.arbitaja.backend.pam.core.domain.enums.ApiKeyState;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.ApiKey;
import com.arbitaja.backend.pam.core.domain.model.ApiKeyKind;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySecret;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySettings;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.PersonalData;
import com.arbitaja.backend.pam.core.domain.model.Role;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.agent.ManageAgentAccountsUseCase;
import com.arbitaja.backend.pam.core.port.out.apikey.ApiKeyRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort;
import com.arbitaja.backend.pam.core.port.out.personaldata.PersonalDataRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.RoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.role.UserRoleRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.security.PasswordEncoderPort;
import com.arbitaja.backend.pam.core.application.user.Usernames;
import com.arbitaja.backend.pam.core.port.out.user.SignupUserRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Agent accounts (spec 0023). Runs in the scoring module's transaction, so registering an agent is one
 * transaction: the account, its role, its key and the agent row commit together or not at all.
 */
@Service
@RequiredArgsConstructor
@Log4j2
public class AgentAccountService implements ManageAgentAccountsUseCase {

    /** The seeded role that holds only RECORD_SCORING_RESULTS. */
    static final String SCORER_ROLE = "scorer";
    static final String USERNAME_PREFIX = "agent-";
    /** The built-in agent's part of its account name, agent-<competition id>-builtin (spec 0042). */
    static final String BUILTIN_NAME = "builtin";

    private final UserRepositoryPort userRepository;
    private final SignupUserRepositoryPort signupUserRepository;
    private final PersonalDataRepositoryPort personalDataRepository;
    private final RoleRepositoryPort roleRepository;
    private final UserRoleRepositoryPort userRoleRepository;
    private final ApiKeyRepositoryPort apiKeys;
    private final CompetitionScopePort competitionScope;
    private final PasswordEncoderPort passwordEncoder;
    private final CurrentActor currentActor;
    private final AccessAdministrationRules rules;
    private final SeparationOfDuties separationOfDuties;
    private final AuditTrail auditTrail;
    private final ApiKeySettings settings;
    private final Clock clock;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public AgentAccount createAccount(@NonNull Integer competitionId, @NonNull String agentName,
                                      @NonNull Instant keyExpiresAt) {
        CurrentActor.Actor actor = currentActor.require();
        String competitionName = competitionName(competitionId);
        // Not the escalation rule (holding every key of `scorer`): organisers register agents without
        // recording scores themselves (decisions/0023, 0033). The account can't log in, and its only keys
        // are agent keys, which work only on the agent API (decisions/0020), so it reports outcomes of the
        // competition's checks and nothing else. Who may manage agents there may create it.
        rules.assertActorHolds(actor, List.of(PermissionCode.MANAGE_SCORING_AGENTS.name()),
            "register a scoring agent in '" + competitionName + "'", competitionId);
        return create(competitionId, competitionName, agentName,
            "Scoring agent " + agentName + " (" + competitionName + ")", keyExpiresAt, actor.id());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public AgentAccount createBuiltinAccount(@NonNull Integer competitionId, @NonNull Instant keyExpiresAt) {
        String competitionName = competitionName(competitionId);
        // The backend itself, at competition creation, at start-up and in the reconcile job: no actor to check.
        // Safe for the reason above (decisions/0033.*, 0037.*): the account can't log in, and its key works
        // only on this competition's agent API. Granted-by and created-by stay empty.
        return create(competitionId, competitionName, BUILTIN_NAME,
            "Server Built-in Agent (" + competitionName + ")", keyExpiresAt, null);
    }

    private AgentAccount create(Integer competitionId, String competitionName, String agentName, String fullName,
                                Instant keyExpiresAt, Integer actorId) {
        Role scorer = roleRepository.findByName(SCORER_ROLE)
            .orElseThrow(() -> EntityNotFoundException.roleByName(SCORER_ROLE));
        String username = USERNAME_PREFIX + competitionId + "-" + agentName;
        Usernames.assertFree(userRepository, signupUserRepository, username, null);
        PersonalData personalData = personalDataRepository.save(PersonalData.builder()
            .fullName(fullName)
            // A reserved domain (RFC 2606): nothing is ever delivered, and no person's address is taken.
            .email(username + "@agents.invalid")
            .createdAt(Timestamp.from(Instant.now(clock)))
            .build());
        // No password login: the hash of a random value nobody knows.
        User user = userRepository.save(User.builder()
            .username(username)
            .saltedPassword(passwordEncoder.encode(UUID.randomUUID().toString()))
            .personalData(personalData)
            .loginEnabled(false)
            .build());
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.USER_CREATED)
            .targetUserId(user.getId())
            .competitionId(competitionId)
            .details(AuditEvent.details("username", username, "via", "scoring agent")));

        separationOfDuties.lockForAssignment();
        userRoleRepository.assign(user.getId(), scorer.getId(), competitionId, actorId);
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.ROLE_ASSIGNED)
            .targetUserId(user.getId())
            .roleId(scorer.getId())
            .competitionId(competitionId)
            .details(AuditEvent.details("username", username, "role_name", scorer.getName(),
                "competition_name", competitionName)));
        separationOfDuties.assertAssignmentsAllowed(user.getId());

        AgentKey key = createKey(user.getId(), username, competitionId, competitionName, keyExpiresAt, actorId);
        log.info("Scoring agent account {} created in competition {}", username, competitionId);
        return new AgentAccount(user.getId(), username, key);
    }

    private String competitionName(Integer competitionId) {
        return competitionScope.findCompetitionName(competitionId)
            .orElseThrow(() -> EntityNotFoundException.competition(competitionId));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public AgentKey renewKey(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull Instant keyExpiresAt) {
        CurrentActor.Actor actor = currentActor.require();
        User user = agentUser(userId);
        return createKey(userId, user.getUsername(), competitionId, competitionName(competitionId), keyExpiresAt,
            actor.id());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public AgentKey renewBuiltinKey(@NonNull Integer userId, @NonNull Integer competitionId,
                                    @NonNull Instant keyExpiresAt, boolean recoverMissingKey) {
        User user = agentUser(userId);
        if (!user.getUsername().equals(USERNAME_PREFIX + competitionId + "-" + BUILTIN_NAME)) {
            throw EntityNotFoundException.user(userId);
        }
        if (recoverMissingKey) {
            makeRoomForRecovery(userId, competitionId);
        }
        return createKey(userId, user.getUsername(), competitionId, competitionName(competitionId), keyExpiresAt, null);
    }

    /** Only the built-in agent has one managed key file. Disabling it removes that file. */
    private void makeRoomForRecovery(Integer userId, Integer competitionId) {
        Instant now = Instant.now(clock);
        long active = apiKeys.countActiveForUpdate(userId, now);
        if (active < settings.maxActivePerUser()) {
            return;
        }
        // Keep the owner lock through createKey, which checks the limit again after these revocations.
        apiKeys.findByUserId(userId).reversed().stream()
            .filter(key -> key.getKind() == ApiKeyKind.AGENT && competitionId.equals(key.getCompetitionId()))
            .filter(key -> key.stateAt(now) == ApiKeyState.ACTIVE)
            .limit(active - settings.maxActivePerUser() + 1)
            .forEach(key -> {
                apiKeys.revoke(key.getId(), now);
                auditTrail.record(AuditEvent.builder()
                    .action(AuditAction.API_KEY_REVOKED)
                    .targetUserId(userId)
                    .competitionId(competitionId)
                    .details(AuditEvent.details("username", key.getOwnerUsername(), "key_name", key.getName(),
                        "key_prefix", key.getKeyPrefix(), "reason", "Built-in agent key recovery")));
            });
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Instant> activeKeyExpiry(@NonNull Integer userId, @NonNull String secret) {
        Instant now = Instant.now(clock);
        return apiKeys.findByHash(ApiKeySecret.hash(secret))
            .filter(key -> userId.equals(key.getUserId()) && key.getKind() == ApiKeyKind.AGENT)
            .filter(key -> key.getRevokedAt() == null && key.getExpiresAt().isAfter(now))
            .map(ApiKey::getExpiresAt);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AgentKeyInfo> keysOf(@NonNull Integer userId) {
        return apiKeys.findByUserId(userId).stream()
            .filter(key -> key.getKind() == ApiKeyKind.AGENT)
            .map(key -> new AgentKeyInfo(key.getId(), key.getKeyPrefix(), key.getCreatedAt(), key.getExpiresAt(),
                key.getLastUsedAt(), key.getRevokedAt()))
            .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String renameAccount(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull String agentName) {
        User user = agentUser(userId);
        String competitionName = competitionName(competitionId);
        String oldUsername = user.getUsername();
        String username = USERNAME_PREFIX + competitionId + "-" + agentName;
        if (username.equals(oldUsername)) {
            return username;
        }
        Usernames.assertFree(userRepository, signupUserRepository, username, null);
        user.setUsername(username);
        PersonalData personalData = user.getPersonalData();
        if (personalData != null) {
            personalData.setFullName("Scoring agent " + agentName + " (" + competitionName + ")");
            personalData.setEmail(username + "@agents.invalid");
            personalDataRepository.save(personalData);
        }
        userRepository.save(user);
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.USER_RENAMED)
            .targetUserId(userId)
            .competitionId(competitionId)
            .details(AuditEvent.details("old_username", oldUsername, "username", username, "via", "scoring agent")));
        return username;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAccount(@NonNull Integer userId) {
        User user = agentUser(userId);
        apiKeys.deleteKeysOfUser(userId);
        userRepository.delete(user);
        if (user.getPersonalData() != null) {
            personalDataRepository.delete(user.getPersonalData());
        }
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.USER_DELETED)
            .targetUserId(userId)
            .details(AuditEvent.details("username", user.getUsername(), "via", "scoring agent")));
    }

    /** Only an agent's script account: never touch a person's account through this port. */
    private User agentUser(Integer userId) {
        return userRepository.findById(userId)
            .filter(user -> !user.isLoginEnabled() && user.getUsername().startsWith(USERNAME_PREFIX))
            .orElseThrow(() -> EntityNotFoundException.user(userId));
    }

    private AgentKey createKey(Integer userId, String username, Integer competitionId, String competitionName,
                               Instant wanted, Integer actorId) {
        Instant now = Instant.now(clock);
        settings.assertCanAddKey(username, apiKeys.countActiveForUpdate(userId, now));
        Instant latest = now.plus(Duration.ofDays(settings.maxLifetimeDays()));
        Instant expiresAt = wanted.isAfter(now) ? wanted : now.plus(Duration.ofDays(settings.defaultLifetimeDays()));
        if (expiresAt.isAfter(latest)) {
            expiresAt = latest;
        }
        ApiKeySecret secret = ApiKeySecret.generate();
        ApiKey saved = apiKeys.create(ApiKey.builder()
            .userId(userId)
            .name("Scoring agent key")
            .keyPrefix(secret.displayPrefix())
            .competitionId(competitionId)
            .kind(ApiKeyKind.AGENT)
            .createdByUserId(actorId)
            .createdAt(now)
            .expiresAt(expiresAt)
            .build(), secret.hash());
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.API_KEY_CREATED)
            .targetUserId(userId)
            .competitionId(competitionId)
            .details(AuditEvent.details("username", username, "key_name", saved.getName(),
                "key_prefix", saved.getKeyPrefix(), "competition_name", competitionName,
                "expires_at", expiresAt.toString(), "kind", ApiKeyKind.AGENT.value())));
        return new AgentKey(saved.getId(), saved.getKeyPrefix(), secret.value(), expiresAt);
    }
}
