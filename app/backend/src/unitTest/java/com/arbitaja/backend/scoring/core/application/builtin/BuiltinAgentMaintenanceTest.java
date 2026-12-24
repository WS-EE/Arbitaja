package com.arbitaja.backend.scoring.core.application.builtin;

import com.arbitaja.backend.scoring.core.application.history.ScoreRecordingRules;
import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinAgentProperties;
import com.arbitaja.backend.scoring.core.domain.model.builtin.HostKeyChecking;
import com.arbitaja.backend.scoring.core.port.out.agent.AgentAccountPort;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentFilesPort.Area;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort.BuiltinAgentRef;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort.ForgottenKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.PlatformTransactionManager;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BuiltinAgentMaintenanceTest {

    private static final Instant NOW = Instant.parse("2026-12-16T10:00:00Z");
    private static final Instant END = NOW.plus(Duration.ofDays(2));

    @Mock
    private BuiltinAgentRepositoryPort repository;
    @Mock
    private BuiltinAgentAccounts accounts;
    @Mock
    private AgentAccountPort accountPort;
    @Mock
    private ScoreRecordingRules rules;
    @Mock
    private PlatformTransactionManager transactions;

    private final MemoryFiles files = new MemoryFiles();
    private BuiltinAgentMaintenance maintenance;

    @BeforeEach
    void setUp() {
        maintenance = maintenance(true);
        when(repository.findServerSettings()).thenReturn(
            new BuiltinAgentRepositoryPort.ServerSettings(HostKeyChecking.ACCEPT_NEW, null, null));
        when(repository.findCompetitionSettings(anyInt())).thenReturn(BuiltinAgentRepositoryPort.CompetitionSettings.NONE);
        when(repository.findCompetitionsUsingServerLogins()).thenReturn(Set.of());
        when(repository.findLiveCompetitionsWithoutBuiltin()).thenReturn(List.of());
    }

    private BuiltinAgentMaintenance maintenance(boolean enabled) {
        return new BuiltinAgentMaintenance(new BuiltinAgentProperties(enabled, "http://frontend:8080/api/", "scripts", "/tmp", 14),
            repository, files, accounts, accountPort, rules, Clock.fixed(NOW, ZoneOffset.UTC), transactions);
    }

    private static BuiltinAgentRef agent(int competitionId, boolean live, boolean enabled) {
        return new BuiltinAgentRef(100 + competitionId, competitionId, "C" + competitionId, 200 + competitionId, enabled,
            false, null, null, END, live);
    }

    @Test
    void aMissingKeyFileGetsANewKey() {
        when(repository.findBuiltinAgents()).thenReturn(List.of(agent(5, true, true)));
        when(accounts.renew(eq(5), anyString(), eq(105), eq(205), eq(END), eq(true)))
            .thenReturn(new AgentAccountPort.Key(1, "arb_abc", "arb_secret", END.plus(Duration.ofDays(7))));

        maintenance.reconcile();

        assertEquals("arb_secret\n", files.text(Area.KEYS, "5.key"));
        assertNotNull(files.config);
    }

    @Test
    void reEnablingAnAgentRecoversTheKeyRemovedOnDisable() {
        files.write(Area.KEYS, "5.key", "arb_current\n".getBytes(StandardCharsets.UTF_8));
        when(repository.findBuiltinAgents()).thenReturn(List.of(agent(5, true, false)));
        maintenance.reconcile();
        assertTrue(files.read(Area.KEYS, "5.key").isEmpty());

        when(repository.findBuiltinAgents()).thenReturn(List.of(agent(5, true, true)));
        when(accounts.renew(5, "C5", 105, 205, END, true))
            .thenReturn(new AgentAccountPort.Key(2, "arb_new", "arb_recovered", END.plus(Duration.ofDays(7))));
        maintenance.reconcile();
        assertEquals("arb_recovered\n", files.text(Area.KEYS, "5.key"));
    }

    @Test
    void anInactiveKeyFileAlsoNeedsRecovery() {
        files.write(Area.KEYS, "5.key", "arb_revoked\n".getBytes(StandardCharsets.UTF_8));
        when(repository.findBuiltinAgents()).thenReturn(List.of(agent(5, true, true)));
        when(accountPort.activeKeyExpiry(205, "arb_revoked")).thenReturn(Optional.empty());
        when(accounts.renew(5, "C5", 105, 205, END, true))
            .thenReturn(new AgentAccountPort.Key(2, "arb_new", "arb_recovered", END.plus(Duration.ofDays(7))));
        maintenance.reconcile();
        assertEquals("arb_recovered\n", files.text(Area.KEYS, "5.key"));
    }

    @Test
    void anActiveKeyFarFromExpiryIsKept() {
        files.write(Area.KEYS, "5.key", "arb_current\n".getBytes(StandardCharsets.UTF_8));
        when(repository.findBuiltinAgents()).thenReturn(List.of(agent(5, true, true)));
        when(accountPort.activeKeyExpiry(205, "arb_current")).thenReturn(Optional.of(END.plus(Duration.ofDays(7))));

        maintenance.reconcile();

        verify(accounts, never()).renew(anyInt(), anyString(), anyInt(), anyInt(), any(), anyBoolean());
        assertEquals("arb_current\n", files.text(Area.KEYS, "5.key"));
    }

    @Test
    void aKeyAboutToExpireIsRenewedOnlyWhenTheRenewalLastsLonger() {
        files.write(Area.KEYS, "5.key", "arb_current\n".getBytes(StandardCharsets.UTF_8));
        when(repository.findBuiltinAgents()).thenReturn(List.of(agent(5, true, true)));
        // Expires in 9 days, within the 14-day warning, but a new key would also end at END + 7 days.
        when(accountPort.activeKeyExpiry(205, "arb_current")).thenReturn(Optional.of(END.plus(Duration.ofDays(7))));
        maintenance.reconcile();
        verify(accounts, never()).renew(anyInt(), anyString(), anyInt(), anyInt(), any(), anyBoolean());

        // The end time moved later: now a renewal is worth it.
        when(accountPort.activeKeyExpiry(205, "arb_current")).thenReturn(Optional.of(NOW.plus(Duration.ofDays(3))));
        when(accounts.renew(eq(5), anyString(), eq(105), eq(205), eq(END), eq(false)))
            .thenReturn(new AgentAccountPort.Key(2, "arb_new", "arb_new_secret", END.plus(Duration.ofDays(7))));
        maintenance.reconcile();
        assertEquals("arb_new_secret\n", files.text(Area.KEYS, "5.key"));
    }

    @Test
    void filesOfArchivedOrDisabledAgentsAndUnknownFilesAreRemoved() {
        files.write(Area.KEYS, "5.key", "arb_a\n".getBytes(StandardCharsets.UTF_8));
        files.write(Area.KEYS, "6.key", "arb_b\n".getBytes(StandardCharsets.UTF_8));
        files.write(Area.KEYS, "7.key", "arb_c\n".getBytes(StandardCharsets.UTF_8));
        files.write(Area.KEYS, "stray", "x".getBytes(StandardCharsets.UTF_8));
        files.write(Area.SECRETS, "server-key-old", "x".getBytes(StandardCharsets.UTF_8));
        files.write(Area.SECRETS, "server-key-used", "x".getBytes(StandardCharsets.UTF_8));
        when(repository.findBuiltinAgents()).thenReturn(List.of(agent(5, true, true), agent(6, false, true), agent(7, true, false)));
        when(accountPort.activeKeyExpiry(205, "arb_a")).thenReturn(Optional.of(END.plus(Duration.ofDays(7))));
        when(repository.findSecretFiles()).thenReturn(Set.of("server-key-used"));

        maintenance.reconcile();

        assertEquals(List.of("5.key"), files.list(Area.KEYS));
        assertEquals(List.of("server-key-used"), files.list(Area.SECRETS));
    }

    @Test
    void liveCompetitionsWithoutTheAgentGetIt() {
        when(repository.findLiveCompetitionsWithoutBuiltin()).thenReturn(List.of(8));
        when(repository.findBuiltinAgents()).thenReturn(List.of(agent(8, true, true)));
        when(accountPort.activeKeyExpiry(208, "arb_eight")).thenReturn(Optional.of(END.plus(Duration.ofDays(7))));
        when(accounts.create(any())).thenReturn(new BuiltinAgentAccounts.Created(null, "arb_eight"));

        maintenance.reconcile();

        assertEquals("arb_eight\n", files.text(Area.KEYS, "8.key"));
    }

    @Test
    void pruneOnlyAcknowledgedRequestsWhenAnotherHostWasAdded() {
        when(repository.findBuiltinAgents()).thenReturn(List.of(agent(5, false, true)));
        var first = new ForgottenKey(5, "10.0.0.1", "SHA256:abc", NOW);
        var second = new ForgottenKey(5, "10.0.0.2", "SHA256:def", NOW.plusSeconds(5));
        when(repository.findAllForgottenKeys()).thenReturn(List.of(first, second));

        maintenance.reconcile();
        verify(repository, never()).deleteForgottenKey(any());

        files.files.put("STATE/forget-applied-5", BuiltinAgentMaintenance.forgetContent(List.of(first)));
        maintenance.reconcile();
        verify(repository).deleteForgottenKey(first);
        verify(repository, never()).deleteForgottenKey(second);
        assertEquals("# forgotten at " + NOW + "\n10.0.0.1 SHA256:abc\n# forgotten at " + NOW.plusSeconds(5)
                + "\n10.0.0.2 SHA256:def\n",
            new String(BuiltinAgentMaintenance.forgetContent(List.of(first, second)), StandardCharsets.UTF_8));
    }

    @Test
    void aLegacyAcknowledgementCoversListedKeysOnlyUpToItsTimestamp() {
        var earlier = new ForgottenKey(5, "a", "SHA256:abc", NOW.minusSeconds(1));
        var again = new ForgottenKey(5, "b", "SHA256:def", NOW.plusSeconds(1));
        var absent = new ForgottenKey(5, "c", "SHA256:ghi", NOW);
        files.files.put("STATE/forget-applied-5",
            ("# forgotten up to " + NOW + "\na SHA256:abc\nb SHA256:def\n").getBytes(StandardCharsets.UTF_8));
        assertEquals(Set.of(earlier), BuiltinAgentMaintenance.acknowledged(files, 5, List.of(earlier, again, absent)));
    }

    @Test
    void forgettingTheSameKeyAgainChangesTheForgetFile() {
        var first = BuiltinAgentMaintenance.forgetContent(List.of(
            new ForgottenKey(5, "10.0.0.1", "SHA256:abc", NOW)));
        var again = BuiltinAgentMaintenance.forgetContent(List.of(
            new ForgottenKey(5, "10.0.0.1", "SHA256:abc", NOW.plusSeconds(60))));
        assertFalse(java.util.Arrays.equals(first, again));
        assertTrue(new String(first, StandardCharsets.UTF_8).endsWith("\n10.0.0.1 SHA256:abc\n"));
    }

    @Test
    void nothingHappensWhenTheBuiltinAgentIsOff() {
        maintenance(false).reconcile();

        assertTrue(files.files.isEmpty());
        assertNull(files.config);
        verify(repository, never()).findBuiltinAgents();
        assertFalse(maintenance(false).enabled());
    }
}
