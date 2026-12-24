package com.arbitaja.backend.pam.core.application.apikey;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.domain.exception.ApiKeyException;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.ApiKey;
import com.arbitaja.backend.pam.core.domain.model.ApiKeyKind;
import com.arbitaja.backend.pam.core.domain.model.ApiKeyPrincipal;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySecret;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySettings;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.apikey.ManageApiKeysUseCase;
import com.arbitaja.backend.pam.core.port.out.apikey.ApiKeyRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.permission.PermissionRepositoryPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApiKeyServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T12:00:00Z");
    private static final CurrentActor.Actor SCORER = new CurrentActor.Actor(7, "scorer1");
    private static final CurrentActor.Actor ADMIN = new CurrentActor.Actor(1, "admin");

    @Mock
    private ApiKeyRepositoryPort apiKeys;
    @Mock
    private UserRepositoryPort userRepository;
    @Mock
    private PermissionRepositoryPort permissionRepository;
    @Mock
    private CurrentActor currentActor;
    @Mock
    private AuditTrail auditTrail;

    private ApiKeyService service;

    @BeforeEach
    void setUp() {
        var effectivePermissions = new com.arbitaja.backend.pam.core.application.permission.EffectivePermissions(
            permissionRepository, org.mockito.Mockito.mock(com.arbitaja.backend.pam.core.port.out.competition.CompetitionScopePort.class));
        service = new ApiKeyService(apiKeys, userRepository, effectivePermissions, currentActor,
            new AccessAdministrationRules(permissionRepository, effectivePermissions), auditTrail, new ApiKeySettings(90, 365, 14, 2),
            Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createsOwnKeyWithDefaultLifetimeAndStoresOnlyTheHash() {
        when(currentActor.require()).thenReturn(SCORER);
        when(permissionRepository.findEffectivePermissionKeys(7, null)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));
        when(apiKeys.create(any(), anyString())).thenAnswer(i -> ((ApiKey) i.getArgument(0)).toBuilder().id(5).build());

        ManageApiKeysUseCase.CreatedApiKey created = service.createOwnKey(
            new ManageApiKeysUseCase.CreateApiKeyCommand("Ansible", null, null));

        ArgumentCaptor<ApiKey> key = ArgumentCaptor.forClass(ApiKey.class);
        ArgumentCaptor<String> hash = ArgumentCaptor.forClass(String.class);
        verify(apiKeys).create(key.capture(), hash.capture());
        assertTrue(created.secret().value().startsWith("arb_"));
        assertEquals(ApiKeySecret.hash(created.secret().value()), hash.getValue());
        assertNotEquals(created.secret().value(), hash.getValue());
        assertEquals(created.secret().displayPrefix(), key.getValue().getKeyPrefix());
        assertEquals(NOW.plus(Duration.ofDays(90)), key.getValue().getExpiresAt());
        assertEquals(7, key.getValue().getCreatedByUserId());
        verify(auditTrail).record(any());
    }

    @Test
    void refusesOwnKeyWithoutRecordPermission() {
        when(currentActor.require()).thenReturn(SCORER);
        when(permissionRepository.findEffectivePermissionKeys(7, null)).thenReturn(Set.of("VIEW_COMPETITIONS"));

        ApiKeyException e = assertThrows(ApiKeyException.class, () -> service.createOwnKey(
            new ManageApiKeysUseCase.CreateApiKeyCommand("Ansible", null, null)));
        assertEquals(403, e.getStatus().value());
    }

    @Test
    void refusesExpiryBeyondTheMaximumAndInThePast() {
        when(currentActor.require()).thenReturn(SCORER);
        when(permissionRepository.findEffectivePermissionKeys(7, null)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));

        assertEquals(400, assertThrows(ApiKeyException.class, () -> service.createOwnKey(
            new ManageApiKeysUseCase.CreateApiKeyCommand("k", null, NOW.plus(Duration.ofDays(366))))).getStatus().value());
        assertEquals(400, assertThrows(ApiKeyException.class, () -> service.createOwnKey(
            new ManageApiKeysUseCase.CreateApiKeyCommand("k", null, NOW.minusSeconds(1)))).getStatus().value());
        verify(apiKeys, never()).create(any(), any());
    }

    @Test
    void refusesMoreActiveKeysThanTheLimit() {
        when(currentActor.require()).thenReturn(SCORER);
        when(permissionRepository.findEffectivePermissionKeys(7, null)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));
        when(apiKeys.countActiveForUpdate(7, NOW)).thenReturn(2L);

        assertEquals(409, assertThrows(ApiKeyException.class, () -> service.createOwnKey(
            new ManageApiKeysUseCase.CreateApiKeyCommand("k", null, null))).getStatus().value());
    }

    @Test
    void adminCannotCreateKeyForUserWithMorePermissions() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(7)).thenReturn(Optional.of(User.builder().id(7).username("scorer1").saltedPassword("x").build()));
        when(permissionRepository.findEffectivePermissionKeys(7, null))
            .thenReturn(Set.of("RECORD_SCORING_RESULTS", "MANAGE_ROLES"));
        when(permissionRepository.findEffectivePermissionKeys(1, null))
            .thenReturn(Set.of("RECORD_SCORING_RESULTS", "MANAGE_API_KEYS"));

        assertThrows(ForbiddenException.class, () -> service.createKey(7,
            new ManageApiKeysUseCase.CreateApiKeyCommand("k", null, null)));
    }

    private ApiKey keyOfScorer(Integer competitionId) {
        return ApiKey.builder().id(9).userId(7).ownerUsername("scorer1").name("k").keyPrefix("arb_abc")
            .competitionId(competitionId).expiresAt(NOW.plusSeconds(60)).build();
    }

    @Test
    void adminCannotRevokeAKeyOfAUserWithMorePermissionsInItsScope() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(7)).thenReturn(Optional.of(User.builder().id(7).username("scorer1").saltedPassword("x").build()));
        when(apiKeys.findById(9)).thenReturn(Optional.of(keyOfScorer(12)));
        when(permissionRepository.findEffectivePermissionKeys(7, 12))
            .thenReturn(Set.of("RECORD_SCORING_RESULTS", "MANAGE_ROLES"));
        when(permissionRepository.findEffectivePermissionKeys(1, 12))
            .thenReturn(Set.of("RECORD_SCORING_RESULTS", "MANAGE_API_KEYS"));

        ForbiddenException e = assertThrows(ForbiddenException.class, () -> service.revokeKey(7, 9));

        assertEquals("You can't revoke a key of 'scorer1': it gives permissions you don't hold yourself (MANAGE_ROLES)",
            e.getMessage());
        verify(apiKeys, never()).revoke(any(), any());
        verify(auditTrail, never()).record(any());
    }

    @Test
    void adminRevokesAKeyOfAUserWhoseKeysTheyHold() {
        when(currentActor.require()).thenReturn(ADMIN);
        when(userRepository.findById(7)).thenReturn(Optional.of(User.builder().id(7).username("scorer1").saltedPassword("x").build()));
        when(apiKeys.findById(9)).thenReturn(Optional.of(keyOfScorer(null)));
        when(permissionRepository.findEffectivePermissionKeys(7, null)).thenReturn(Set.of("RECORD_SCORING_RESULTS"));
        when(permissionRepository.findEffectivePermissionKeys(1, null))
            .thenReturn(Set.of("RECORD_SCORING_RESULTS", "MANAGE_API_KEYS"));

        service.revokeKey(7, 9);

        verify(apiKeys).revoke(9, NOW);
        verify(auditTrail).record(any());
    }

    @Test
    void revokingYourOwnKeyNeedsNoEscalationCheck() {
        when(currentActor.require()).thenReturn(SCORER);
        when(apiKeys.findById(9)).thenReturn(Optional.of(keyOfScorer(12)));

        service.revokeOwnKey(9);

        verify(apiKeys).revoke(9, NOW);
        verify(permissionRepository, never()).findEffectivePermissionKeys(any(), any());
    }

    @Test
    void authenticatesActiveKeyAndMarksItUsed() {
        ApiKeySecret secret = ApiKeySecret.generate();
        ApiKey key = ApiKey.builder().id(5).userId(7).ownerUsername("scorer1").competitionId(3)
            .expiresAt(NOW.plusSeconds(60)).build();
        when(apiKeys.findByHash(secret.hash())).thenReturn(Optional.of(key));

        Optional<ApiKeyPrincipal> principal = service.authenticate(secret.value());

        assertEquals(new ApiKeyPrincipal(5, 7, "scorer1", 3, ApiKeyKind.SCORE), principal.orElseThrow());
        verify(apiKeys).markUsed(5, NOW);
        verify(apiKeys, never()).revokeOtherAgentKeys(any(), any(), any());
    }

    @Test
    void usingARenewedAgentKeyRevokesTheOlderAgentKeys() {
        // Spec 0023: renewing gives a new key and the old one stops once the agent uses the new one.
        ApiKeySecret secret = ApiKeySecret.generate();
        ApiKey key = ApiKey.builder().id(9).userId(7).ownerUsername("agent-3-lab").competitionId(3)
            .kind(ApiKeyKind.AGENT).expiresAt(NOW.plusSeconds(60)).build();
        when(apiKeys.findByHash(secret.hash())).thenReturn(Optional.of(key));

        Optional<ApiKeyPrincipal> principal = service.authenticate(secret.value());

        assertEquals(ApiKeyKind.AGENT, principal.orElseThrow().kind());
        verify(apiKeys).revokeOtherAgentKeys(7, 9, NOW);
    }

    @Test
    void rejectsExpiredRevokedUnknownAndMalformedKeys() {
        ApiKeySecret expired = ApiKeySecret.generate();
        ApiKeySecret revoked = ApiKeySecret.generate();
        when(apiKeys.findByHash(expired.hash())).thenReturn(Optional.of(
            ApiKey.builder().id(1).userId(7).expiresAt(NOW).build()));
        when(apiKeys.findByHash(revoked.hash())).thenReturn(Optional.of(
            ApiKey.builder().id(2).userId(7).expiresAt(NOW.plusSeconds(60)).revokedAt(NOW.minusSeconds(1)).build()));
        when(apiKeys.findByHash(eq(ApiKeySecret.hash("arb_unknown")))).thenReturn(Optional.empty());

        assertTrue(service.authenticate(expired.value()).isEmpty());
        assertTrue(service.authenticate(revoked.value()).isEmpty());
        assertTrue(service.authenticate("arb_unknown").isEmpty());
        assertTrue(service.authenticate("not-a-key").isEmpty());
        verify(apiKeys, never()).markUsed(any(), any());
    }
}
