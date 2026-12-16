package com.arbitaja.backend.scoring.core.port.in.builtin;

import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinLogin;
import com.arbitaja.backend.scoring.core.domain.model.builtin.EffectiveLogin;
import com.arbitaja.backend.scoring.core.domain.model.builtin.HostKeyChecking;
import com.arbitaja.backend.scoring.core.domain.model.builtin.SecretKind;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort;
import lombok.Builder;
import lombok.NonNull;

import java.time.Instant;
import java.util.List;

/**
 * Setting up the Server Built-in Agent from the browser (spec 0042, decisions/0037.*): the server-wide
 * settings with MANAGE_BUILTIN_AGENT, each competition's own logins and host keys with MANAGE_SCORING_AGENTS
 * there. Secrets go straight to the agent's volume; only their fingerprints and who set them when are kept.
 */
public interface ManageBuiltinAgentUseCase {

    /** The non-secret part of one login: the competition's default ({@code targetHostId} null) or a host's. */
    @Builder
    record LoginSettings(Integer targetHostId, boolean jump, String user, Integer port) {
    }

    @Builder
    record ServerCommand(String hostKeyChecking, LoginSettings defaultLogin, LoginSettings defaultJumpLogin) {
    }

    /** {@code logins} replaces the user and port of every login of the competition; secrets stay. */
    @Builder
    record CompetitionCommand(String hostKeyChecking, List<LoginSettings> logins) {
    }

    record SecretCommand(Integer targetHostId, boolean jump, SecretKind kind, String value) {
        /** Never prints the secret. */
        @Override
        public String toString() {
            return "SecretCommand[targetHostId=" + targetHostId + ", jump=" + jump + ", kind=" + kind + "]";
        }
    }

    /** Whether the agent runs: the most recent poll over every competition, and the version it reported. */
    record AgentStatus(Instant lastSeenAt, String version, int competitions, int enabled) {
    }

    record ServerView(BuiltinAgentRepositoryPort.ServerSettings settings, List<BuiltinLogin> logins,
                      List<BuiltinAgentRepositoryPort.CompetitionChoice> competitions, AgentStatus status) {
    }

    /** A target host of the competition and the logins the agent will use for it and its jump host. */
    record HostView(Integer hostId, String name, boolean hasJump, EffectiveLogin target, EffectiveLogin jump) {
    }

    record CompetitionView(boolean useServerLogins, HostKeyChecking hostKeyChecking,
                           HostKeyChecking serverHostKeyChecking, List<BuiltinLogin> logins, List<HostView> hosts) {
    }

    record LearnedKey(String hostName, String keyType, String fingerprint) {
    }

    record HostKeysView(List<BuiltinAgentRepositoryPort.TrustedKey> trusted, List<LearnedKey> learned) {
    }

    ServerView getServer();

    ServerView updateServer(@NonNull ServerCommand command, @NonNull String actorUsername);

    void setServerSecret(@NonNull SecretCommand command, @NonNull String actorUsername);

    void removeServerSecret(boolean jump, @NonNull SecretKind kind);

    /** Allows a competition to use the server's default logins, or stops it. */
    void setUseServerLogins(@NonNull Integer competitionId, boolean useServerLogins);

    CompetitionView getCompetition(@NonNull Integer competitionId);

    CompetitionView updateCompetition(@NonNull Integer competitionId, @NonNull CompetitionCommand command);

    void setCompetitionSecret(@NonNull Integer competitionId, @NonNull SecretCommand command,
                              @NonNull String actorUsername);

    void removeCompetitionSecret(@NonNull Integer competitionId, Integer targetHostId, boolean jump,
                                 @NonNull SecretKind kind);

    HostKeysView getHostKeys(@NonNull Integer competitionId);

    BuiltinAgentRepositoryPort.TrustedKey addHostKey(@NonNull Integer competitionId, @NonNull String hostName,
                                                    @NonNull String key, @NonNull String actorUsername);

    /** Removes a hand-entered key with this fingerprint, or forgets a learned one, for the host name. */
    void removeHostKey(@NonNull Integer competitionId, @NonNull String hostName, @NonNull String fingerprint,
                       @NonNull String actorUsername);
}
