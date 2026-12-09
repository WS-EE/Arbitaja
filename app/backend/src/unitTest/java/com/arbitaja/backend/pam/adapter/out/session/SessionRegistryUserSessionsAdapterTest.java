package com.arbitaja.backend.pam.adapter.out.session;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionRegistryUserSessionsAdapterTest {

    private final SessionRegistryImpl registry = new SessionRegistryImpl();
    private final SessionRegistryUserSessionsAdapter adapter = new SessionRegistryUserSessionsAdapter(registry);

    private static UserDetails user(String name) {
        return User.withUsername(name).password("x").authorities("VIEW_COMPETITIONS").build();
    }

    @Test
    void endsEverySessionOfTheUserAndNoOneElses() {
        registry.registerNewSession("bob-1", user("bob"));
        registry.registerNewSession("bob-2", user("bob"));
        registry.registerNewSession("alice-1", user("alice"));

        adapter.endSessionsOf("bob");

        assertTrue(registry.getSessionInformation("bob-1").isExpired());
        assertTrue(registry.getSessionInformation("bob-2").isExpired());
        assertFalse(registry.getSessionInformation("alice-1").isExpired());
    }
}
