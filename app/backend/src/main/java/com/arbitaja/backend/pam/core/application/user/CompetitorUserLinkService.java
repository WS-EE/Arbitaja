package com.arbitaja.backend.pam.core.application.user;

import com.arbitaja.backend.pam.core.application.access.AccessAdministrationRules;
import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.application.audit.AuditTrail;
import com.arbitaja.backend.pam.core.application.permission.SessionPermissions;
import com.arbitaja.backend.pam.core.domain.enums.AuditAction;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.arbitaja.backend.pam.core.domain.exception.ForbiddenException;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.domain.model.PersonalData;
import com.arbitaja.backend.pam.core.domain.model.User;
import com.arbitaja.backend.pam.core.port.in.user.CompetitorUserLinkUseCase;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    public Optional<LinkedUser> findUser(@NonNull Integer userId) {
        return userRepository.findById(userId).map(CompetitorUserLinkService::toLinked);
    }

    @Override
    public List<LinkedUser> findPossibleUsers(String email, String fullName) {
        Map<Integer, LinkedUser> found = new LinkedHashMap<>();
        if (email != null && !email.isBlank()) {
            userRepository.findByEmailIgnoreCase(email.trim()).forEach(user -> found.put(user.getId(), toLinked(user)));
        }
        if (fullName != null && !fullName.isBlank()) {
            userRepository.findByFullNameIgnoreCase(fullName.trim())
                .forEach(user -> found.putIfAbsent(user.getId(), toLinked(user)));
        }
        // Agents' accounts can't be linked: not a hint.
        found.keySet().removeIf(userId -> userRepository.findAgentOfAccount(userId).isPresent());
        return List.copyOf(found.values());
    }

    @Override
    public Optional<String> refusalToLink(@NonNull LinkedUser user) {
        // A competitor linked to an agent's account would make the agent a competitor there, and the
        // conflict-of-interest rule would take its RECORD_SCORING_RESULTS (decisions/0013.*).
        Optional<UserRepositoryPort.AgentRef> agent = userRepository.findAgentOfAccount(user.userId());
        if (agent.isPresent()) {
            return Optional.of("User '" + user.username() + "' is the account of scoring agent '"
                + agent.get().agentName() + "' in '" + agent.get().competitionName()
                + "': a competitor can't be linked to an agent");
        }
        return refusal(user, PermissionCode.ASSIGN_ROLES, "link a competitor to");
    }

    @Override
    public void recordLink(@NonNull LinkedUser user, @NonNull Integer competitorId, String competitorAlias) {
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.COMPETITOR_LINKED_TO_USER)
            .targetUserId(user.userId())
            .details(AuditEvent.details("username", user.username(),
                "competitor_id", competitorId, "competitor_alias", competitorAlias)));
    }

    @Override
    public void recordUnlink(@NonNull LinkedUser user, @NonNull Integer competitorId, String competitorAlias) {
        auditTrail.record(AuditEvent.builder()
            .action(AuditAction.COMPETITOR_UNLINKED_FROM_USER)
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
        PersonalData data = user.getPersonalData();
        return new LinkedUser(user.getId(), user.getUsername(),
            data == null ? null : data.getFullName(),
            data == null ? null : data.getEmail(),
            data == null || data.getSchool() == null ? null : data.getSchool().getId());
    }
}
