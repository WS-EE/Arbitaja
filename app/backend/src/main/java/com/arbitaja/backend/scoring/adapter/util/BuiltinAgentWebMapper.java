package com.arbitaja.backend.scoring.adapter.util;

import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request.BuiltinLoginRequest;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinAgentCompetitionResponse;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinAgentServerResponse;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinCompetitionChoiceResponse;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinEffectiveLoginResponse;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinHostKeyResponse;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinHostLoginResponse;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinLoginResponse;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinSecretInfoResponse;
import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinLogin;
import com.arbitaja.backend.scoring.core.domain.model.builtin.EffectiveLogin;
import com.arbitaja.backend.scoring.core.port.in.builtin.ManageBuiltinAgentUseCase;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Stream;

/** The Server Built-in Agent's settings between the use cases and the web (spec 0042). Never carries a secret. */
@Component
public class BuiltinAgentWebMapper {

    public ManageBuiltinAgentUseCase.LoginSettings toSettings(BuiltinLoginRequest request, boolean server, boolean jump) {
        if (request == null) {
            return new ManageBuiltinAgentUseCase.LoginSettings(null, jump, null, null);
        }
        return new ManageBuiltinAgentUseCase.LoginSettings(server ? null : request.hostId(),
            server ? jump : Boolean.TRUE.equals(request.jump()), request.user(), request.port());
    }

    public BuiltinAgentServerResponse toResponse(ManageBuiltinAgentUseCase.ServerView view) {
        BuiltinAgentRepositoryPort.ServerSettings settings = view.settings();
        return new BuiltinAgentServerResponse(view.status().lastSeenAt(), view.status().version(),
            view.status().competitions(), view.status().enabled(), settings.hostKeyChecking().value(),
            settings.updatedAt(), settings.updatedBy(),
            toResponse(find(view.logins(), false), false), toResponse(find(view.logins(), true), true),
            view.competitions().stream().map(c -> new BuiltinCompetitionChoiceResponse(c.competitionId(), c.name(),
                c.archived(), c.useServerLogins())).toList());
    }

    public BuiltinAgentCompetitionResponse toResponse(ManageBuiltinAgentUseCase.CompetitionView view) {
        return new BuiltinAgentCompetitionResponse(view.useServerLogins(),
            view.hostKeyChecking() == null ? null : view.hostKeyChecking().value(),
            view.serverHostKeyChecking().value(),
            view.logins().stream().map(login -> toResponse(login, login.isJump())).toList(),
            view.hosts().stream().map(host -> new BuiltinHostLoginResponse(host.hostId(), host.name(), host.hasJump(),
                toResponse(host.target()), toResponse(host.jump()))).toList());
    }

    public List<BuiltinHostKeyResponse> toResponse(ManageBuiltinAgentUseCase.HostKeysView view) {
        return Stream.concat(
            view.trusted().stream().map(this::toResponse),
            view.learned().stream().map(k -> new BuiltinHostKeyResponse(k.hostName(), k.keyType(), k.fingerprint(),
                "learned", null, null))).toList();
    }

    public BuiltinHostKeyResponse toResponse(BuiltinAgentRepositoryPort.TrustedKey key) {
        return new BuiltinHostKeyResponse(key.key().hostName(), key.key().keyType(), key.key().fingerprint(),
            "entered", key.addedAt(), key.addedBy());
    }

    private static BuiltinLoginResponse toResponse(BuiltinLogin login, boolean jump) {
        if (login == null) {
            BuiltinSecretInfoResponse none = new BuiltinSecretInfoResponse(false, null, null, null);
            return new BuiltinLoginResponse(null, null, jump, null, null, none, none);
        }
        return new BuiltinLoginResponse(login.getTargetHostId(), login.getTargetHostName(), login.isJump(),
            login.getUser(), login.getPort(),
            new BuiltinSecretInfoResponse(login.hasKey(), login.getKeyFingerprint(), login.getKeySetAt(), login.getKeySetBy()),
            new BuiltinSecretInfoResponse(login.hasPassword(), null, login.getPasswordSetAt(), login.getPasswordSetBy()));
    }

    private static BuiltinEffectiveLoginResponse toResponse(EffectiveLogin login) {
        return new BuiltinEffectiveLoginResponse(login.user(), login.userFrom(), login.port(), login.portFrom(),
            login.keyFingerprint(), login.keyFrom(), login.password(), login.passwordFrom(), login.missing());
    }

    private static BuiltinLogin find(List<BuiltinLogin> logins, boolean jump) {
        return logins.stream().filter(l -> l.getTargetHostId() == null && l.isJump() == jump).findFirst().orElse(null);
    }
}
