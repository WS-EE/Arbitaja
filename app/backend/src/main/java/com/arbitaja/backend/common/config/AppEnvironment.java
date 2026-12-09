package com.arbitaja.backend.common.config;

import java.util.Locale;

/**
 * Where the backend runs, from {@code app.environment} ({@code APP_ENVIRONMENT}, spec 0018):
 * {@code production} (the default) enforces the startup safety checks and gets no sample data;
 * {@code dev} and {@code test} skip the checks and get the sample data. The same value is the
 * Liquibase context.
 */
public enum AppEnvironment {
    PRODUCTION, DEV, TEST;

    public static final String PROPERTY = "app.environment";

    /** Refuses an unknown value, so a typo ("prod") can't silently switch the checks off. */
    public static AppEnvironment parse(String value) {
        String v = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return switch (v) {
            case "production" -> PRODUCTION;
            case "dev" -> DEV;
            case "test" -> TEST;
            default -> throw new UnsafeConfigurationException("APP_ENVIRONMENT",
                "APP_ENVIRONMENT is '" + value + "'; it must be production, dev or test.",
                "Leave APP_ENVIRONMENT unset (production) on a real server, or set dev or test.");
        };
    }
}
