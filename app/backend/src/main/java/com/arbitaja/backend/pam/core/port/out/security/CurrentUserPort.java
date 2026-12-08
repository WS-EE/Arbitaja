package com.arbitaja.backend.pam.core.port.out.security;

import java.util.Optional;

/**
 * The username of whoever makes the current request, for the escalation rules and the audit
 * trail. Empty outside a request or without a login.
 */
public interface CurrentUserPort {

    Optional<String> currentUsername();
}
