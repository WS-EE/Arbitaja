package com.arbitaja.backend.scoring.core.port.out.builtin;

import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinLogin;
import com.arbitaja.backend.scoring.core.domain.model.builtin.HostKeyChecking;
import com.arbitaja.backend.scoring.core.domain.model.builtin.SecretKind;
import com.arbitaja.backend.scoring.core.domain.model.builtin.SshHostKey;
import lombok.NonNull;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The Server Built-in Agent's settings (spec 0042): no secrets, only their generated file names, fingerprints,
 * and who set them when.
 */
public interface BuiltinAgentRepositoryPort {

    record ServerSettings(HostKeyChecking hostKeyChecking, Instant updatedAt, String updatedBy) {
    }

    record CompetitionSettings(boolean useServerLogins, HostKeyChecking hostKeyChecking) {
        public static final CompetitionSettings NONE = new CompetitionSettings(false, null);
    }

    /** A competition's built-in agent with what reconcile and the admin page need. */
    record BuiltinAgentRef(Integer agentId, Integer competitionId, String competitionName, Integer userId,
                           boolean enabled, boolean defaultAgent, Instant lastSeenAt, String agentVersion,
                           Instant endTime, boolean live) {
    }

    /** A competition for the admins' list of competitions allowed to use the server's logins. */
    record CompetitionChoice(Integer competitionId, String name, boolean archived, boolean useServerLogins) {
    }

    record TrustedKey(Integer id, Integer competitionId, SshHostKey key, Instant addedAt, String addedBy) {
    }

    record ForgottenKey(Integer competitionId, String hostName, String fingerprint, Instant forgottenAt) {
    }

    ServerSettings findServerSettings();

    void saveServerSettings(@NonNull HostKeyChecking hostKeyChecking, @NonNull Instant at, Integer userId);

    CompetitionSettings findCompetitionSettings(@NonNull Integer competitionId);

    void saveHostKeyChecking(@NonNull Integer competitionId, HostKeyChecking hostKeyChecking);

    void saveUseServerLogins(@NonNull Integer competitionId, boolean useServerLogins);

    /** Every competition that isn't deleted, with whether it may use the server's logins. */
    List<CompetitionChoice> findCompetitionChoices();

    /** The ids of competitions allowed to use the server's logins. */
    Set<Integer> findCompetitionsUsingServerLogins();

    /** The server's logins ({@code competitionId} null) or a competition's, with their target hosts' names. */
    List<BuiltinLogin> findLogins(Integer competitionId);

    /** Every login, the server's and every competition's. */
    List<BuiltinLogin> findAllLogins();

    Optional<BuiltinLogin> findLogin(Integer competitionId, Integer targetHostId, boolean jump);

    /** Inserts or updates the user and port of the login, keeping its secrets; returns it. */
    BuiltinLogin saveLogin(Integer competitionId, Integer targetHostId, boolean jump, String user, Integer port);

    /** Sets (fileName given) or clears (null) one secret of the login. */
    void saveSecret(@NonNull Integer loginId, @NonNull SecretKind kind, String fileName, String fingerprint,
                    Instant at, Integer userId);

    void deleteLogin(@NonNull Integer loginId);

    /** Every secret file name a login refers to. */
    Set<String> findSecretFiles();

    List<TrustedKey> findTrustedKeys(Integer competitionId);

    /** Every competition's hand-entered keys. */
    List<TrustedKey> findAllTrustedKeys();

    TrustedKey addTrustedKey(@NonNull Integer competitionId, @NonNull SshHostKey key, @NonNull Instant at, Integer userId);

    void deleteTrustedKey(@NonNull Integer id);

    List<ForgottenKey> findForgottenKeys(Integer competitionId);

    List<ForgottenKey> findAllForgottenKeys();

    /** Adds the entry, or moves its time to now if it is there, so the agent applies the list again. */
    void addForgottenKey(@NonNull Integer competitionId, @NonNull String hostName, @NonNull String fingerprint,
                         @NonNull Instant at, Integer userId);

    /** Once the agent has applied a competition's forget list, its entries can go. */
    void deleteForgottenKeys(@NonNull Integer competitionId);

    /** Every built-in agent, live competitions and others. */
    List<BuiltinAgentRef> findBuiltinAgents();

    Optional<BuiltinAgentRef> findBuiltinAgent(@NonNull Integer competitionId);

    /** Competitions that aren't archived or deleted and have no built-in agent yet. */
    List<Integer> findLiveCompetitionsWithoutBuiltin();
}
