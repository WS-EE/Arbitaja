package com.arbitaja.backend.pam.adapter.in.web.session;

import com.arbitaja.backend.pam.adapter.in.web.session.dto.response.SessionResponse;
import com.arbitaja.backend.pam.adapter.util.DtoMapper;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.pam.core.domain.model.AccessSession;
import com.arbitaja.backend.pam.core.port.in.session.GetSessionUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import com.arbitaja.backend.pam.adapter.in.web.session.dto.request.SetActiveRolesRequest;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/v2/user/me/session")
@RequiredArgsConstructor
@Tag(name = "Session", description = "What the logged-in user may do")
public class SessionControllerV2 {

    private final GetSessionUseCase getSessionUseCase;

    @Operation(summary = "The current session",
        description = "SessionRoles and SessionPermissions: your role assignments and effective permissions, "
            + "globally and per competition. Needs only a login.")
    @SecurityRequirement(name = "basicAuth")
    @GetMapping
    public ResponseEntity<SessionResponse> currentSession(Authentication authentication) {
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            throw new AuthenticationRequiredException();
        }
        return ResponseEntity.ok(toResponse(getSessionUseCase.currentSession(authentication.getName())));
    }

    @Operation(summary = "Switch roles on or off",
        description = "DSD: switches on exactly the listed roles from dynamic separation-of-duties sets for this login "
            + "session; the other switchable roles go off. 400 for a role you don't hold or that isn't switchable, 409 "
            + "if a dynamic set would have too many roles active.")
    @SecurityRequirement(name = "basicAuth")
    @PutMapping("/active-roles")
    public ResponseEntity<SessionResponse> setActiveRoles(Authentication authentication,
                                                          @RequestBody SetActiveRolesRequest request) {
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            throw new AuthenticationRequiredException();
        }
        return ResponseEntity.ok(toResponse(getSessionUseCase.setActiveRoles(authentication.getName(),
            request.roleIds() == null ? List.of() : request.roleIds())));
    }

    private static SessionResponse toResponse(AccessSession session) {
        Map<String, List<PermissionCode>> perCompetition = new LinkedHashMap<>();
        session.competitionPermissions().forEach((id, keys) -> perCompetition.put(String.valueOf(id), toCodes(keys)));
        return new SessionResponse(session.userId(), session.username(),
            session.assignments().stream().map(DtoMapper::toRoleAssignmentResponse).toList(),
            toCodes(session.permissions()), perCompetition,
            session.switchableRoles().stream()
                .map(r -> new com.arbitaja.backend.pam.adapter.in.web.role.dto.response.RoleRefResponse(r.id(), r.name()))
                .toList(),
            List.copyOf(session.activeSwitchableRoleIds()));
    }

    private static List<PermissionCode> toCodes(Set<String> keys) {
        return Arrays.stream(PermissionCode.values()).filter(code -> keys.contains(code.name())).toList();
    }
}
