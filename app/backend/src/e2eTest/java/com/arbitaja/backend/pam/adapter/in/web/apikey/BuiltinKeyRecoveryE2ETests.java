package com.arbitaja.backend.pam.adapter.in.web.apikey;

import com.arbitaja.backend.ArbitajaBackendApplication;
import com.arbitaja.backend.pam.adapter.in.web.PamWebE2EBase;
import com.arbitaja.backend.pam.core.domain.exception.ApiKeyException;
import com.arbitaja.backend.pam.core.port.in.agent.ManageAgentAccountsUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(classes = ArbitajaBackendApplication.class, properties = {
    "app.api-keys.max-active-per-user=1", "app.builtin-agent.enabled=false"
})
@AutoConfigureMockMvc
@Transactional
class BuiltinKeyRecoveryE2ETests extends PamWebE2EBase {

    @Autowired
    private ManageAgentAccountsUseCase accounts;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void recoveryReplacesTheLostKeyAtTheLimit() {
        int competition = fixture.competition();
        Instant expiry = Instant.now().plus(7, ChronoUnit.DAYS);
        var account = accounts.createBuiltinAccount(competition, expiry);

        var replacement = accounts.renewBuiltinKey(account.userId(), competition, expiry, true);

        assertTrue(accounts.activeKeyExpiry(account.userId(), account.key().secret()).isEmpty());
        assertTrue(accounts.activeKeyExpiry(account.userId(), replacement.secret()).isPresent());
        assertEquals(1, jdbc.queryForObject(
            "SELECT count(*) FROM api_key WHERE user_id = ? AND revoked_at IS NULL AND expires_at > now()",
            Integer.class, account.userId()));
        assertEquals(1, jdbc.queryForObject(
            "SELECT count(*) FROM audit_event WHERE competition_id = ? AND action = 'API_KEY_REVOKED'",
            Integer.class, competition));
    }

    @Test
    void normalRenewalAtTheLimitKeepsTheWorkingKey() {
        int competition = fixture.competition();
        Instant expiry = Instant.now().plus(7, ChronoUnit.DAYS);
        var account = accounts.createBuiltinAccount(competition, expiry);

        assertThrows(ApiKeyException.class,
            () -> accounts.renewBuiltinKey(account.userId(), competition, expiry, false));
        assertTrue(accounts.activeKeyExpiry(account.userId(), account.key().secret()).isPresent());
    }
}
