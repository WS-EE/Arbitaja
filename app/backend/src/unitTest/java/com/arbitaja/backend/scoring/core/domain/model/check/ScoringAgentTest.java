package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScoringAgentTest {

    private static ScoringAgent agent(List<String> allowed) {
        return ScoringAgent.builder().name("lab").allowedAddresses(allowed)
            .roundIntervalSeconds(120).concurrency(8).build();
    }

    @Test
    void withoutAllowedAddressesEveryAddressIsAllowed() {
        assertTrue(agent(List.of()).allowsAddress("203.0.113.9"));
    }

    @Test
    void onlyAddressesInsideTheRangesAreAllowed() {
        ScoringAgent agent = agent(List.of("10.0.0.0/8", "2001:db8::/32", "192.0.2.7"));
        assertTrue(agent.allowsAddress("10.200.1.1"));
        assertTrue(agent.allowsAddress("2001:db8::1"));
        assertTrue(agent.allowsAddress("192.0.2.7"));
        assertFalse(agent.allowsAddress("192.0.2.8"));
        assertFalse(agent.allowsAddress("11.0.0.1"));
    }

    @Test
    void anUnknownOrNamedAddressIsRefusedWithoutALookup() {
        ScoringAgent agent = agent(List.of("127.0.0.0/8"));
        assertFalse(agent.allowsAddress(null));
        assertFalse(agent.allowsAddress(""));
        assertFalse(agent.allowsAddress("localhost"));
    }

    @Test
    void settingsAreChecked() {
        assertDoesNotThrow(() -> agent(List.of("10.0.0.0/8")).validate());
        assertThrows(ValidationException.class, () -> agent(List.of("10.0.0.0/33")).validate());
        assertThrows(ValidationException.class, () -> agent(List.of()).toBuilder().roundIntervalSeconds(29).build().validate());
        assertThrows(ValidationException.class, () -> agent(List.of()).toBuilder().concurrency(65).build().validate());
        assertThrows(ValidationException.class, () -> agent(List.of()).toBuilder().name("Lab Agent").build().validate());
    }
}
