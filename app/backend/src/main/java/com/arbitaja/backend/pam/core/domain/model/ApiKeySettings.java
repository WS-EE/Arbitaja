package com.arbitaja.backend.pam.core.domain.model;

import com.arbitaja.backend.pam.core.domain.exception.ApiKeyException;

/**
 * The four {@code API_KEY_*} settings (spec 0005, "Key settings"). They apply when a key is
 * created; lowering a limit later doesn't change existing keys.
 */
public record ApiKeySettings(
    int defaultLifetimeDays,
    int maxLifetimeDays,
    int expiryWarningDays,
    int maxActivePerUser
) {
    public ApiKeySettings {
        requirePositive("API_KEY_DEFAULT_LIFETIME_DAYS", defaultLifetimeDays);
        requirePositive("API_KEY_MAX_LIFETIME_DAYS", maxLifetimeDays);
        requirePositive("API_KEY_EXPIRY_WARNING_DAYS", expiryWarningDays);
        requirePositive("API_KEY_MAX_ACTIVE_PER_USER", maxActivePerUser);
        if (defaultLifetimeDays > maxLifetimeDays) {
            throw new IllegalArgumentException("API_KEY_DEFAULT_LIFETIME_DAYS (" + defaultLifetimeDays
                + ") must not be longer than API_KEY_MAX_LIFETIME_DAYS (" + maxLifetimeDays + ")");
        }
    }

    public void assertCanAddKey(String username, long activeKeys) {
        if (activeKeys >= maxActivePerUser) {
            throw ApiKeyException.tooManyActiveKeys(username, maxActivePerUser);
        }
    }

    private static void requirePositive(String name, int value) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be a positive whole number, not " + value);
        }
    }
}
