package com.arbitaja.backend.pam.core.application.apikey;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.permission.EffectivePermissions;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.domain.enums.ApiKeyState;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.exception.ApiKeyException;
import com.arbitaja.backend.pam.core.domain.exception.EntityInUseException;
import com.arbitaja.backend.pam.core.domain.exception.EntityNotFoundException;
import com.arbitaja.backend.pam.core.domain.model.ApiKey;
import com.arbitaja.backend.pam.core.domain.model.ApiKeyKind;
import com.arbitaja.backend.pam.core.domain.model.ApiKeyPrincipal;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySecret;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySettings;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.apikey.AuthenticateApiKeyUseCase;
import com.arbitaja.backend.pam.core.port.in.apikey.ManageApiKeysUseCase;
import com.arbitaja.backend.pam.core.port.out.apikey.ApiKeyRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.RECORD_SCORING_RESULTS;

/**
 * Personal API keys (spec 0005 phase 3): creating, listing and revoking them, and checking a
 * key on a score request.
 */
@Service
@RequiredArgsConstructor
@Log4j2
@Transactional
public class ApiKeyService implements ManageApiKeysUseCase, AuthenticateApiKeyUseCase {

    private final ApiKeyRepositoryPort apiKeys;
    private final UserRepositoryPort userRepository;
    private final EffectivePermissions effectivePermissions;
    private final CurrentActor currentActor;
    private final AccessAdministrationRules rules;
    private final AuditTrail auditTrail;
    private final ApiKeySettings settings;
    private final Clock clock;

    @Override
    public ApiKeySettings settings() {
        return settings;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ApiKey> listOwnKeys() {
        return apiKeys.findByUserId(currentActor.require().id());
    }

    @Override
    public CreatedApiKey createOwnKey(CreateApiKeyCommand command) {
        CurrentActor.Actor actor = currentActor.require();
        if (!canRecord(actor.id(), command.competitionId())) {
            throw ApiKeyException.youCannotRecord();
        }
        return create(actor.id(), actor.username(), command, actor);
    }

    @Override
    public void revokeOwnKey(Integer keyId) {
        revoke(findKey(currentActor.require().id(), keyId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ApiKey> listKeys(Integer userId) {
        requireUser(userId);
        return apiKeys.findByUserId(userId);
    }

    @Override
    public CreatedApiKey createKey(Integer userId, CreateApiKeyCommand command) {
        CurrentActor.Actor actor = currentActor.require();
        User owner = requireUser(userId);
        if (!userId.equals(actor.id())) {
            // No escalation: a key acts as its owner, so the admin must hold everything the owner holds.
            rules.assertActorHolds(actor, effectivePermissions.keysOf(userId, command.competitionId()),
                "create a key for '" + owner.getUsername() + "'", command.competitionId());
        }
        if (!canRecord(userId, command.competitionId())) {
            throw ApiKeyException.ownerCannotRecord(owner.getUsername());
        }
        return create(userId, owner.getUsername(), command, actor);
    }

    @Override
    public void revokeKey(Integer userId, Integer keyId) {
        CurrentActor.Actor actor = currentActor.require();
        User owner = requireUser(userId);
        ApiKey key = findKey(userId, keyId);
        if (!userId.equals(actor.id())) {
            // No takeover (spec 0038): switching off someone's key needs what the key could do, as creating it does.
            rules.assertActorHolds(actor, effectivePermissions.keysOf(userId, key.getCompetitionId()),
                "revoke a key of '" + owner.getUsername() + "'", key.getCompetitionId());
        }
        revoke(key);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ApiKey> listAllKeys(Integer ownerUserId, Integer competitionId, ApiKeyState state, Pageable pageable) {
        return apiKeys.findPaged(ownerUserId, competitionId, state, Instant.now(clock), pageable);
    }

    @Override
    public Optional<ApiKeyPrincipal> authenticate(String secret) {
        if (secret == null || !secret.startsWith(ApiKeySecret.PREFIX)) {
            return Optional.empty();
        }
        Instant now = Instant.now(clock);
        return apiKeys.findByHash(ApiKeySecret.hash(secret))
            .filter(key -> key.stateAt(now) == ApiKeyState.ACTIVE)
            // Older versions allowed personal keys on registered agent accounts.
            .filter(key -> key.getKind() == ApiKeyKind.AGENT || userRepository.findAgentOfAccount(key.getUserId()).isEmpty())
            .map(key -> {
                apiKeys.markUsed(key.getId(), now);
                if (key.getKind() == ApiKeyKind.AGENT) {
                    // A renewed agent key replaces the old one as soon as the agent uses it (spec 0023).
                    apiKeys.revokeOtherAgentKeys(key.getUserId(), key.getId(), now);
                }
                return new ApiKeyPrincipal(key.getId(), key.getUserId(), key.getOwnerUsername(), key.getCompetitionId(),
                    key.getKind());
            });
    }

    private CreatedApiKey create(Integer userId, String username, CreateApiKeyCommand command, CurrentActor.Actor actor) {
        if (userRepository.findAgentOfAccount(userId).isPresent()) {
            throw EntityInUseException.agentCredentials();
        }
        if (command.name() == null || command.name().isBlank()) {
            throw ApiKeyException.nameRequired();
        }
        String competitionName = null;
        if (command.competitionId() != null) {
            competitionName = apiKeys.findCompetitionName(command.competitionId())
                .orElseThrow(() -> EntityNotFoundException.competition(command.competitionId()));
        }

        Instant now = Instant.now(clock);
        Instant expiresAt = command.expiresAt() != null
            ? command.expiresAt()
            : now.plus(Duration.ofDays(settings.defaultLifetimeDays()));
        if (!expiresAt.isAfter(now)) {
            throw ApiKeyException.expiryInPast();
        }
        if (expiresAt.isAfter(now.plus(Duration.ofDays(settings.maxLifetimeDays())))) {
            throw ApiKeyException.expiryTooLate(settings.maxLifetimeDays());
        }
        settings.assertCanAddKey(username, apiKeys.countActiveForUpdate(userId, now));

        ApiKeySecret secret = ApiKeySecret.generate();
        ApiKey saved = apiKeys.create(ApiKey.builder()
            .userId(userId)
            .name(command.name().trim())
            .keyPrefix(secret.displayPrefix())
            .competitionId(command.competitionId())
            .createdByUserId(actor.id())
            .createdAt(now)
            .expiresAt(expiresAt)
            .build(), secret.hash());

        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.API_KEY_CREATED)
            .targetUserId(userId)
            .competitionId(command.competitionId())
            .details(AuditEvent.details("username", username, "key_name", saved.getName(),
                "key_prefix", saved.getKeyPrefix(), "competition_name", competitionName,
                "expires_at", expiresAt.toString())));
        log.info("API key {} created for user {}", saved.getKeyPrefix(), username);
        return new CreatedApiKey(saved, secret);
    }

    private void revoke(ApiKey key) {
        if (key.getRevokedAt() != null) {
            return;
        }
        apiKeys.revoke(key.getId(), Instant.now(clock));
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.API_KEY_REVOKED)
            .targetUserId(key.getUserId())
            .competitionId(key.getCompetitionId())
            .details(AuditEvent.details("username", key.getOwnerUsername(), "key_name", key.getName(),
                "key_prefix", key.getKeyPrefix())));
    }

    private ApiKey findKey(Integer userId, Integer keyId) {
        return apiKeys.findById(keyId)
            .filter(k -> k.getUserId().equals(userId))
            .orElseThrow(() -> EntityNotFoundException.apiKey(keyId));
    }

    /** The owner holds RECORD_SCORING_RESULTS in the key's scope (and doesn't compete there). */
    private boolean canRecord(Integer userId, Integer competitionId) {
        return effectivePermissions.keysOf(userId, competitionId).contains(RECORD_SCORING_RESULTS.name());
    }

    private User requireUser(Integer userId) {
        return userRepository.findById(userId).orElseThrow(() -> EntityNotFoundException.user(userId));
    }
}
