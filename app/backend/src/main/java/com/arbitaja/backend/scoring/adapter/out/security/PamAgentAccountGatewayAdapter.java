package com.arbitaja.backend.scoring.adapter.out.security;

import com.arbitaja.backend.pam.core.port.in.agent.ManageAgentAccountsUseCase;
import com.arbitaja.backend.scoring.core.port.out.agent.AgentAccountPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Reaches PAM's agent accounts (spec 0023); an {@code out/security} gateway, the one place a module calls PAM.
 */
@Component
@RequiredArgsConstructor
public class PamAgentAccountGatewayAdapter implements AgentAccountPort {

    private final ManageAgentAccountsUseCase agentAccounts;

    @Override
    public Account create(@NonNull Integer competitionId, @NonNull String agentName, @NonNull Instant keyExpiresAt) {
        ManageAgentAccountsUseCase.AgentAccount account = agentAccounts.createAccount(competitionId, agentName, keyExpiresAt);
        return new Account(account.userId(), account.username(), key(account.key()));
    }

    @Override
    public Key renewKey(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull Instant keyExpiresAt) {
        return key(agentAccounts.renewKey(userId, competitionId, keyExpiresAt));
    }

    @Override
    public List<KeyInfo> keysOf(@NonNull Integer userId) {
        return agentAccounts.keysOf(userId).stream()
            .map(k -> new KeyInfo(k.keyId(), k.keyPrefix(), k.createdAt(), k.expiresAt(), k.lastUsedAt(), k.revokedAt()))
            .toList();
    }

    @Override
    public String rename(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull String agentName) {
        return agentAccounts.renameAccount(userId, competitionId, agentName);
    }

    @Override
    public void delete(@NonNull Integer userId) {
        agentAccounts.deleteAccount(userId);
    }

    private static Key key(ManageAgentAccountsUseCase.AgentKey key) {
        return new Key(key.keyId(), key.keyPrefix(), key.secret(), key.expiresAt());
    }
}
