package com.arbitaja.backend.pam.adapter.in.web.apikey;

import com.arbitaja.backend.common.PagedResponse;
import com.arbitaja.backend.pam.adapter.in.web.annotations.RequiresPermission;
import com.arbitaja.backend.pam.adapter.in.web.apikey.dto.request.CreateApiKeyRequest;
import com.arbitaja.backend.pam.adapter.in.web.apikey.dto.response.ApiKeyResponse;
import com.arbitaja.backend.pam.adapter.in.web.apikey.dto.response.ApiKeySettingsResponse;
import com.arbitaja.backend.pam.adapter.in.web.apikey.dto.response.CreatedApiKeyResponse;
import com.arbitaja.backend.pam.adapter.in.web.shared.dto.response.GeneralMessageResponse;
import com.arbitaja.backend.pam.core.domain.enums.ApiKeyState;
import com.arbitaja.backend.pam.core.domain.model.ApiKey;
import com.arbitaja.backend.pam.core.domain.model.ApiKeySettings;
import com.arbitaja.backend.pam.core.port.in.apikey.ManageApiKeysUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import static com.arbitaja.backend.pam.core.domain.enums.PermissionCode.MANAGE_API_KEYS;

/**
 * Personal API keys (spec 0005 phase 3). Your own keys need a login (creating one also needs
 * RECORD_SCORING_RESULTS); other users' keys and the overview need MANAGE_API_KEYS.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "API Keys v2", description = "Personal API keys for recording scores")
public class ApiKeyControllerV2 {

    private final ManageApiKeysUseCase manageApiKeysUseCase;
    private final Clock clock;

    @Operation(summary = "Key settings", description = "Default and maximum lifetime, warning period and active-key limit")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/v2/api-keys/settings")
    public ResponseEntity<ApiKeySettingsResponse> getSettings() {
        ApiKeySettings s = manageApiKeysUseCase.settings();
        return ResponseEntity.ok(new ApiKeySettingsResponse(s.defaultLifetimeDays(), s.maxLifetimeDays(),
            s.expiryWarningDays(), s.maxActivePerUser()));
    }

    @Operation(summary = "My API keys", description = "Your keys, newest first, revoked and expired ones included")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/v2/user/me/api-keys")
    public ResponseEntity<List<ApiKeyResponse>> listOwnKeys() {
        return ResponseEntity.ok(manageApiKeysUseCase.listOwnKeys().stream().map(this::toResponse).toList());
    }

    @Operation(summary = "Create my API key", description = "Needs RECORD_SCORING_RESULTS. The secret is in this response only.")
    @SecurityRequirement(name = "basicAuth")
    @PostMapping("/v2/user/me/api-keys")
    public ResponseEntity<CreatedApiKeyResponse> createOwnKey(@RequestBody CreateApiKeyRequest request) {
        return created(manageApiKeysUseCase.createOwnKey(toCommand(request)));
    }

    @Operation(summary = "Revoke my API key")
    @SecurityRequirement(name = "basicAuth")
    @DeleteMapping("/v2/user/me/api-keys/{id}")
    public ResponseEntity<GeneralMessageResponse> revokeOwnKey(@PathVariable Integer id) {
        manageApiKeysUseCase.revokeOwnKey(id);
        return ResponseEntity.ok(new GeneralMessageResponse("API key revoked"));
    }

    @Operation(summary = "A user's API keys")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/v2/user/{userId}/api-keys")
    @RequiresPermission(MANAGE_API_KEYS)
    public ResponseEntity<List<ApiKeyResponse>> listKeys(@PathVariable Integer userId) {
        return ResponseEntity.ok(manageApiKeysUseCase.listKeys(userId).stream().map(this::toResponse).toList());
    }

    @Operation(summary = "Create an API key for a user",
        description = "For example for a script account. The user must be able to record scores, and you must hold "
            + "every permission they hold. The secret is in this response only.")
    @SecurityRequirement(name = "basicAuth")
    @PostMapping("/v2/user/{userId}/api-keys")
    @RequiresPermission(MANAGE_API_KEYS)
    public ResponseEntity<CreatedApiKeyResponse> createKey(@PathVariable Integer userId,
                                                           @RequestBody CreateApiKeyRequest request) {
        return created(manageApiKeysUseCase.createKey(userId, toCommand(request)));
    }

    @Operation(summary = "Revoke a user's API key")
    @SecurityRequirement(name = "basicAuth")
    @DeleteMapping("/v2/user/{userId}/api-keys/{id}")
    @RequiresPermission(MANAGE_API_KEYS)
    public ResponseEntity<GeneralMessageResponse> revokeKey(@PathVariable Integer userId, @PathVariable Integer id) {
        manageApiKeysUseCase.revokeKey(userId, id);
        return ResponseEntity.ok(new GeneralMessageResponse("API key revoked"));
    }

    @Operation(summary = "All API keys", description = "Every key of every user; every filter is optional")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping("/v2/api-keys")
    @RequiresPermission(MANAGE_API_KEYS)
    public ResponseEntity<PagedResponse<ApiKeyResponse>> listAllKeys(
        @RequestParam(name = "owner_user_id", required = false) Integer ownerUserId,
        @RequestParam(name = "competition_id", required = false) Integer competitionId,
        @RequestParam(required = false) ApiKeyState state,
        @PageableDefault(size = 20, sort = "expiresAt", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(PagedResponse.from(
            manageApiKeysUseCase.listAllKeys(ownerUserId, competitionId, state, pageable).map(this::toResponse)));
    }

    private ResponseEntity<CreatedApiKeyResponse> created(ManageApiKeysUseCase.CreatedApiKey created) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(new CreatedApiKeyResponse(toResponse(created.key()), created.secret().value()));
    }

    private static ManageApiKeysUseCase.CreateApiKeyCommand toCommand(CreateApiKeyRequest request) {
        return new ManageApiKeysUseCase.CreateApiKeyCommand(request.name(), request.competitionId(), request.expiresAt());
    }

    private ApiKeyResponse toResponse(ApiKey key) {
        Instant now = Instant.now(clock);
        return new ApiKeyResponse(key.getId(), key.getUserId(), key.getOwnerUsername(), key.getName(),
            key.getKeyPrefix(), key.getCompetitionId(), key.getCompetitionName(), key.getCreatedByUsername(),
            key.getCreatedAt(), key.getExpiresAt(), key.getLastUsedAt(), key.getRevokedAt(), key.stateAt(now),
            key.expiresSoon(now, manageApiKeysUseCase.settings().expiryWarningDays()));
    }
}
