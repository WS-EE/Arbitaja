package com.arbitaja.backend.pam.core.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiKeySettingsTest {

    @Test
    void acceptsTheDefaults() {
        assertEquals(90, new ApiKeySettings(90, 365, 14, 10).defaultLifetimeDays());
    }

    @Test
    void refusesNonPositiveValuesAndDefaultLongerThanMaximum() {
        assertThrows(IllegalArgumentException.class, () -> new ApiKeySettings(0, 365, 14, 10));
        assertThrows(IllegalArgumentException.class, () -> new ApiKeySettings(90, 365, 14, -1));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> new ApiKeySettings(400, 365, 14, 10));
        assertTrue(e.getMessage().contains("API_KEY_MAX_LIFETIME_DAYS"));
    }

    @Test
    void secretsAreLongRandomAndHashedWithSha256() {
        ApiKeySecret a = ApiKeySecret.generate();
        ApiKeySecret b = ApiKeySecret.generate();
        assertTrue(a.value().startsWith("arb_"));
        assertEquals(4 + 43, a.value().length());
        assertTrue(!a.value().equals(b.value()));
        assertEquals(64, a.hash().length());
        assertEquals(12, a.displayPrefix().length());
        assertTrue(!a.toString().contains(a.value()));
    }
}
