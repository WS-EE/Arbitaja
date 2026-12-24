package com.arbitaja.backend.scoring.adapter.out.security;

import com.arbitaja.backend.pam.core.port.in.agent.ManageAgentAccountsUseCase;
import com.arbitaja.backend.scoring.core.domain.exception.DomainException;
import com.arbitaja.backend.scoring.core.port.out.agent.AgentAccountPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Reaches PAM's agent accounts (spec 0023); an {@code out/security} gateway, the one place a module calls PAM.
 * PAM's refusals (a taken username, a missing key) become scoring {@link DomainException}s with the same status
 * and message, so the scoring module answers them as 403 or 409 instead of 500.
 */
@Component
@RequiredArgsConstructor
public class PamAgentAccountGatewayAdapter implements AgentAccountPort {

    private final ManageAgentAccountsUseCase agentAccounts;

    @Override
    public Account create(@NonNull Integer competitionId, @NonNull String agentName, @NonNull Instant keyExpiresAt) {
        ManageAgentAccountsUseCase.AgentAccount account = pam(() -> agentAccounts.createAccount(competitionId, agentName, keyExpiresAt));
        return new Account(account.userId(), account.username(), key(account.key()));
    }

    @Override
    public Account createBuiltin(@NonNull Integer competitionId, @NonNull Instant keyExpiresAt) {
        ManageAgentAccountsUseCase.AgentAccount account = pam(() -> agentAccounts.createBuiltinAccount(competitionId, keyExpiresAt));
        return new Account(account.userId(), account.username(), key(account.key()));
    }

    @Override
    public Key renewBuiltinKey(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull Instant keyExpiresAt,
                               boolean recoverMissingKey) {
        return key(pam(() -> agentAccounts.renewBuiltinKey(userId, competitionId, keyExpiresAt, recoverMissingKey)));
    }

    @Override
    public Optional<Instant> activeKeyExpiry(@NonNull Integer userId, @NonNull String secret) {
        return pam(() -> agentAccounts.activeKeyExpiry(userId, secret));
    }

    @Override
    public Key renewKey(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull Instant keyExpiresAt) {
        return key(pam(() -> agentAccounts.renewKey(userId, competitionId, keyExpiresAt)));
    }

    @Override
    public List<KeyInfo> keysOf(@NonNull Integer userId) {
        return pam(() -> agentAccounts.keysOf(userId)).stream()
            .map(k -> new KeyInfo(k.keyId(), k.keyPrefix(), k.createdAt(), k.expiresAt(), k.lastUsedAt(), k.revokedAt()))
            .toList();
    }

    @Override
    public String rename(@NonNull Integer userId, @NonNull Integer competitionId, @NonNull String agentName) {
        return pam(() -> agentAccounts.renameAccount(userId, competitionId, agentName));
    }

    @Override
    public void delete(@NonNull Integer userId) {
        pam(() -> {
            agentAccounts.deleteAccount(userId);
            return null;
        });
    }

    private static <T> T pam(Supplier<T> call) {
        try {
            return call.get();
        } catch (com.arbitaja.backend.pam.core.domain.exception.DomainException e) {
            throw new DomainException(e.getMessage(), e.getStatus());
        }
    }

    private static Key key(ManageAgentAccountsUseCase.AgentKey key) {
        return new Key(key.keyId(), key.keyPrefix(), key.secret(), key.expiresAt());
    }
}
