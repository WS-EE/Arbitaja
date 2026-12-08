package com.arbitaja.backend.pam.core.application.audit;

import com.arbitaja.backend.pam.core.application.access.CurrentActor;
import com.arbitaja.backend.pam.core.domain.model.AuditEvent;
import com.arbitaja.backend.pam.core.port.out.audit.AuditEventRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Writes audit events in the transaction of the change they describe, so a change that rolls
 * back leaves no event behind. The actor is whoever makes the current request.
 */
@Component
@RequiredArgsConstructor
public class AuditTrail {

    private final AuditEventRepositoryPort auditEvents;
    private final CurrentActor currentActor;

    public void record(AuditEvent.AuditEventBuilder event) {
        Optional<CurrentActor.Actor> actor = currentActor.find();
        AuditEvent built = event.build();
        Map<String, Object> details = new LinkedHashMap<>();
        actor.ifPresent(a -> details.put("actor_username", a.username()));
        if (built.getDetails() != null) {
            details.putAll(built.getDetails());
        }
        auditEvents.record(event
            .actorUserId(actor.map(CurrentActor.Actor::id).orElse(null))
            .details(details)
            .build());
    }
}
