package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.application.permission.SessionPermissions;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.user.CompetitorUserLinkUseCase;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CompetitorUserLinkService implements CompetitorUserLinkUseCase {

    private final UserRepositoryPort userRepository;
    private final CurrentActor currentActor;
    private final SessionPermissions sessionPermissions;
    private final AccessAdministrationRules rules;
    private final AuditTrail auditTrail;

    @Override
    public Optional<LinkedUser> findUserByEmail(@NonNull String email) {
        return userRepository.findByEmailIgnoreCase(email.trim()).stream().findFirst().map(CompetitorUserLinkService::toLinked);
    }

    @Override
    public Optional<LinkedUser> findUserByPersonalData(@NonNull Integer personalDataId) {
        return userRepository.findByPersonalDataId(personalDataId).map(CompetitorUserLinkService::toLinked);
    }

    @Override
    public Optional<String> refusalToLink(@NonNull LinkedUser user) {
        return refusal(user, PermissionCode.ASSIGN_ROLES, "link a competitor to");
    }

    @Override
    public Optional<String> refusalToEditPersonalData(@NonNull LinkedUser user) {
        return refusal(user, PermissionCode.MANAGE_USERS, "change the name, email or school of");
    }

    @Override
    public void recordLink(@NonNull LinkedUser user, @NonNull Integer competitorId, String competitorAlias) {
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.COMPETITOR_LINKED_TO_USER)
            .targetUserId(user.userId())
            .details(AuditEvent.details("username", user.username(),
                "competitor_id", competitorId, "competitor_alias", competitorAlias)));
    }

    private Optional<String> refusal(LinkedUser user, PermissionCode needed, String what) {
        CurrentActor.Actor actor = currentActor.require();
        if (!sessionPermissions.keysOf(actor.id(), null).contains(needed.name())) {
            return Optional.of("You can't " + what + " user '" + user.username() + "': you need " + needed.name());
        }
        try {
            rules.assertActorOutranks(actor, user.userId(), user.username(), what);
            return Optional.empty();
        } catch (ForbiddenException e) {
            return Optional.of(e.getMessage());
        }
    }

    private static LinkedUser toLinked(User user) {
        return new LinkedUser(user.getId(), user.getUsername(),
            user.getPersonalData() == null ? null : user.getPersonalData().getId());
    }
}
