package com.arbitaja.backend.pam.adapter.config;

import com.arbitaja.backend.pam.core.domain.model.ApiKeySettings;
import lombok.extern.log4j.Log4j2;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Reads the {@code API_KEY_*} settings ({@code app.api-keys.*} in application.yaml) and refuses
 * to start when one is not a positive whole number or the default lifetime is longer than the
 * maximum. Also warns once if the removed shared {@code API_KEY} is still set.
 */
@Configuration
@Log4j2
public class ApiKeySettingsConfig {

    static final String PREFIX = "app.api-keys.";

    @Bean
    public ApiKeySettings apiKeySettings(Environment environment) {
        if (environment.getProperty("API_KEY") != null) {
            log.warn("API_KEY is set but no longer used: the shared key was replaced by personal API keys."
                + " Create a key for each script under the user's profile (see docs/app/add_history.md),"
                + " then remove API_KEY from the environment.");
        }
        try {
            return new ApiKeySettings(
                readInt(environment, "default-lifetime-days", "API_KEY_DEFAULT_LIFETIME_DAYS"),
                readInt(environment, "max-lifetime-days", "API_KEY_MAX_LIFETIME_DAYS"),
                readInt(environment, "expiry-warning-days", "API_KEY_EXPIRY_WARNING_DAYS"),
                readInt(environment, "max-active-per-user", "API_KEY_MAX_ACTIVE_PER_USER"));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid API key settings: " + e.getMessage(), e);
        }
    }

    private static int readInt(Environment environment, String key, String variable) {
        String value = environment.getProperty(PREFIX + key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(variable + " is not set (" + PREFIX + key + ")");
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(variable + " must be a positive whole number, not '" + value + "'");
        }
    }
}
