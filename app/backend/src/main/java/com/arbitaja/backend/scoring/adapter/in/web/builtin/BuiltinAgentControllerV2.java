package com.arbitaja.backend.scoring.adapter.in.web.builtin;

import com.arbitaja.backend.scoring.adapter.in.web.annotations.RequiresScoringPermission;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request.BuiltinAgentCompetitionRequest;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request.BuiltinAgentServerRequest;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request.BuiltinHostKeyRequest;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request.BuiltinSecretRequest;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request.BuiltinServerLoginsRequest;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinAgentCompetitionResponse;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinAgentServerResponse;
import com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.response.BuiltinHostKeyResponse;
import com.arbitaja.backend.scoring.adapter.in.web.shared.dto.response.GeneralMessageResponse;
import com.arbitaja.backend.scoring.adapter.util.BuiltinAgentWebMapper;
import com.arbitaja.backend.scoring.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.scoring.core.domain.model.builtin.SecretKind;
import com.arbitaja.backend.scoring.core.port.in.builtin.ManageBuiltinAgentUseCase;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.MANAGE_BUILTIN_AGENT;
import static com.arbitaja.backend.scoring.core.domain.enums.ScoringPermissionCode.MANAGE_SCORING_AGENTS;

/**
 * The Server Built-in Agent's settings (spec 0042, decisions/0037.*): the server's with the global
 * MANAGE_BUILTIN_AGENT, a competition's with MANAGE_SCORING_AGENTS there. Secrets are write-only. Every endpoint
 * answers 404 while {@code BUILTIN_AGENT_ENABLED} is off.
 */
@RestController
@RequiredArgsConstructor
public class BuiltinAgentControllerV2 {

    private static final String COMPETITION = "/v2/scoring/competition/{competitionId}/builtin-agent";

    private final ManageBuiltinAgentUseCase builtinAgent;
    private final BuiltinAgentWebMapper mapper;

    // The server's settings

    @GetMapping("/v2/scoring/builtin-agent")
    @RequiresScoringPermission(MANAGE_BUILTIN_AGENT)
    @Operation(summary = "The built-in agent's server settings",
        description = "Whether it runs (the most recent poll over every competition and its version), host key "
            + "checking, the default logins without secrets, and the competitions allowed to use them.")
    public ResponseEntity<BuiltinAgentServerResponse> getServer() {
        return ResponseEntity.ok(mapper.toResponse(builtinAgent.getServer()));
    }

    @PutMapping(value = "/v2/scoring/builtin-agent", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(MANAGE_BUILTIN_AGENT)
    @Operation(summary = "Change the built-in agent's server settings",
        description = "Host key checking (strict, accept-new or off) and the user and port of the default login "
            + "and default jump login. Their private keys and passwords are set with PUT /v2/scoring/builtin-agent/secret.")
    public ResponseEntity<BuiltinAgentServerResponse> updateServer(@RequestBody @Valid BuiltinAgentServerRequest request) {
        return ResponseEntity.ok(mapper.toResponse(builtinAgent.updateServer(new ManageBuiltinAgentUseCase.ServerCommand(
            request.hostKeyChecking(), mapper.toSettings(request.defaultLogin(), true, false),
            mapper.toSettings(request.defaultJumpLogin(), true, true)), username())));
    }

    @PutMapping(value = "/v2/scoring/builtin-agent/secret", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(MANAGE_BUILTIN_AGENT)
    @Operation(summary = "Set a private key or password of a server default login",
        description = "kind private_key (unencrypted OpenSSH or PEM, at most 16 KB, no passphrase) or password. "
            + "Written to the agent's volume; never shown again, only a key's fingerprint.")
    public ResponseEntity<GeneralMessageResponse> setServerSecret(@RequestBody @Valid BuiltinSecretRequest request) {
        builtinAgent.setServerSecret(command(request), username());
        return ResponseEntity.ok(new GeneralMessageResponse("Saved"));
    }

    @DeleteMapping("/v2/scoring/builtin-agent/secret")
    @RequiresScoringPermission(MANAGE_BUILTIN_AGENT)
    @Operation(summary = "Remove a private key or password of a server default login")
    public ResponseEntity<GeneralMessageResponse> removeServerSecret(@RequestParam(defaultValue = "false") boolean jump,
                                                                     @RequestParam String kind) {
        builtinAgent.removeServerSecret(jump, SecretKind.of(kind));
        return ResponseEntity.ok(new GeneralMessageResponse("Removed"));
    }

    @PutMapping(value = "/v2/scoring/builtin-agent/competitions/{competitionId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(MANAGE_BUILTIN_AGENT)
    @Operation(summary = "Allow a competition to use the server's default logins, or stop it",
        description = "Off by default. Refused while the competition is archived.")
    public ResponseEntity<GeneralMessageResponse> setUseServerLogins(@PathVariable Integer competitionId,
                                                                     @RequestBody @Valid BuiltinServerLoginsRequest request) {
        builtinAgent.setUseServerLogins(competitionId, request.useServerLogins());
        return ResponseEntity.ok(new GeneralMessageResponse("Saved"));
    }

    // A competition's settings

    @GetMapping(COMPETITION + "/logins")
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "The competition's built-in agent logins",
        description = "Its own logins without secrets, and the login the agent will use for each target host and "
            + "its jump host, with where each part comes from and what is missing.")
    public ResponseEntity<BuiltinAgentCompetitionResponse> getLogins(@PathVariable Integer competitionId) {
        return ResponseEntity.ok(mapper.toResponse(builtinAgent.getCompetition(competitionId)));
    }

    @PutMapping(value = COMPETITION + "/logins", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Change the competition's built-in agent logins",
        description = "host_key_checking strict, accept-new or null (the server's). logins replaces the user and "
            + "port of every login; secrets stay until removed.")
    public ResponseEntity<BuiltinAgentCompetitionResponse> updateLogins(@PathVariable Integer competitionId,
                                                                        @RequestBody @Valid BuiltinAgentCompetitionRequest request) {
        List<ManageBuiltinAgentUseCase.LoginSettings> logins = request.logins() == null ? List.of()
            : request.logins().stream().map(login -> mapper.toSettings(login, false, false)).toList();
        return ResponseEntity.ok(mapper.toResponse(builtinAgent.updateCompetition(competitionId,
            new ManageBuiltinAgentUseCase.CompetitionCommand(request.hostKeyChecking(), logins))));
    }

    @PutMapping(value = COMPETITION + "/secret", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Set a private key or password of a competition's built-in agent login",
        description = "host_id null for the competition's default login. kind private_key (unencrypted OpenSSH or "
            + "PEM, at most 16 KB, no passphrase) or password. Never shown again, only a key's fingerprint.")
    public ResponseEntity<GeneralMessageResponse> setSecret(@PathVariable Integer competitionId,
                                                            @RequestBody @Valid BuiltinSecretRequest request) {
        builtinAgent.setCompetitionSecret(competitionId, command(request), username());
        return ResponseEntity.ok(new GeneralMessageResponse("Saved"));
    }

    @DeleteMapping(COMPETITION + "/secret")
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Remove a private key or password of a competition's built-in agent login")
    public ResponseEntity<GeneralMessageResponse> removeSecret(@PathVariable Integer competitionId,
                                                               @RequestParam(name = "host_id", required = false) Integer hostId,
                                                               @RequestParam(defaultValue = "false") boolean jump,
                                                               @RequestParam String kind) {
        builtinAgent.removeCompetitionSecret(competitionId, hostId, jump, SecretKind.of(kind));
        return ResponseEntity.ok(new GeneralMessageResponse("Removed"));
    }

    @GetMapping(COMPETITION + "/host-keys")
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "The host keys the competition's built-in agent trusts",
        description = "Keys entered by hand (source entered) and keys it learned under accept-new (source learned).")
    public ResponseEntity<List<BuiltinHostKeyResponse>> getHostKeys(@PathVariable Integer competitionId) {
        return ResponseEntity.ok(mapper.toResponse(builtinAgent.getHostKeys(competitionId)));
    }

    @PostMapping(value = COMPETITION + "/host-keys", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Enter a host key for the competition's built-in agent",
        description = "For strict checking: trusted for the host name before any learned key.")
    public ResponseEntity<BuiltinHostKeyResponse> addHostKey(@PathVariable Integer competitionId,
                                                             @RequestBody @Valid BuiltinHostKeyRequest request) {
        return ResponseEntity.status(201).body(mapper.toResponse(
            builtinAgent.addHostKey(competitionId, request.hostName(), request.key(), username())));
    }

    @DeleteMapping(COMPETITION + "/host-keys")
    @RequiresScoringPermission(value = MANAGE_SCORING_AGENTS, competitionParam = "competitionId")
    @Operation(summary = "Remove an entered host key or forget a learned one",
        description = "A forgotten key is learned again on the next connection under accept-new.")
    public ResponseEntity<GeneralMessageResponse> removeHostKey(@PathVariable Integer competitionId,
                                                                @RequestParam(name = "host_name") String hostName,
                                                                @RequestParam String fingerprint) {
        builtinAgent.removeHostKey(competitionId, hostName, fingerprint, username());
        return ResponseEntity.ok(new GeneralMessageResponse("Removed"));
    }

    private static ManageBuiltinAgentUseCase.SecretCommand command(BuiltinSecretRequest request) {
        return new ManageBuiltinAgentUseCase.SecretCommand(request.hostId(), Boolean.TRUE.equals(request.jump()),
            SecretKind.of(request.kind()), request.value());
    }

    private static String username() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            throw new AuthenticationRequiredException();
        }
        return auth.getName();
    }
}
