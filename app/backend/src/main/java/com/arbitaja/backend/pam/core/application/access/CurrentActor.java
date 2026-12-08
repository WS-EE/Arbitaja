package com.arbitaja.backend.pam.core.application.access;

import com.arbitaja.backend.pam.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.pam.core.port.out.security.CurrentUserPort;
import com.arbitaja.backend.pam.core.port.out.user.UserRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Who makes the current request, as a user id and name: the subject of the escalation rules
 * and the actor of audit events.
 */
@Component
@RequiredArgsConstructor
public class CurrentActor {

    private final CurrentUserPort currentUserPort;
    private final UserRepositoryPort userRepository;

    public record Actor(Integer id, String username) {
    }

    public Optional<Actor> find() {
        return currentUserPort.currentUsername()
            .flatMap(username -> userRepository.findIdByUsername(username)
                .map(id -> new Actor(id, username)));
    }

    /** The actor of an administrative function; 401 without a login. */
    public Actor require() {
        return find().orElseThrow(AuthenticationRequiredException::new);
    }
}
