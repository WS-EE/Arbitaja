package com.arbitaja.backend.common.config;

import lombok.extern.log4j.Log4j2;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;

/**
 * Settings a production backend refuses to start with (spec 0018). Outside production the same
 * settings may be missing or weak, so dev and tests start without any setup.
 */
@Log4j2
public final class StartupSafetyChecks {

    static final int MIN_REMEMBER_ME_KEY_LENGTH = 32;
    static final int MIN_ADMIN_PASSWORD_LENGTH = 12;
    /** Values that were ever defaults or examples in this repository. */
    static final Set<String> KNOWN_REMEMBER_ME_KEYS = Set.of("somesecret", "changemetoarandomsecret");
    static final Set<String> KNOWN_ADMIN_PASSWORDS = Set.of("admin", "arbitaja", "123");

    private StartupSafetyChecks() {
    }

    /** This path also becomes a public Spring Security matcher and a literal nginx location. */
    public static void assertApiDocsPathSafe(String path) {
        if (!path.matches("(/[A-Za-z0-9._~-]+)+") || path.matches(".*?/\\.{1,2}(/.*)?")
            || path.matches("/(api|v2|swagger|swagger-ui)(/.*)?|/(login-user|logout|health|error)")) {
            throw new UnsafeConfigurationException("API_DOCS_ENDPOINT", "The path is invalid or reserved.",
                "Use a separate path such as /api-docs or /openapi.");
        }
    }

    /**
     * The key that signs remember-me cookies. In production it must be set, unknown and at least 32
     * characters; elsewhere a missing key becomes a random one (cookies then don't survive a restart).
     */
    public static String rememberMeKey(String configured, AppEnvironment environment) {
        boolean blank = configured == null || configured.isBlank();
        if (environment != AppEnvironment.PRODUCTION) {
            if (blank) {
                log.warn("APP_REMEMBER_ME_KEY is not set; using a random key ({} only)", environment);
                return randomKey();
            }
            return configured;
        }
        String action = "Set APP_REMEMBER_ME_KEY to a random secret of at least " + MIN_REMEMBER_ME_KEY_LENGTH
            + " characters, for example the output of `openssl rand -base64 48`.";
        if (blank) {
            throw new UnsafeConfigurationException("APP_REMEMBER_ME_KEY", "it is not set.", action);
        }
        if (KNOWN_REMEMBER_ME_KEYS.contains(configured.trim().toLowerCase(Locale.ROOT))) {
            throw new UnsafeConfigurationException("APP_REMEMBER_ME_KEY",
                "it is a published example value, so anyone could forge remember-me cookies.", action);
        }
        if (configured.length() < MIN_REMEMBER_ME_KEY_LENGTH) {
            throw new UnsafeConfigurationException("APP_REMEMBER_ME_KEY",
                "it is shorter than " + MIN_REMEMBER_ME_KEY_LENGTH + " characters.", action);
        }
        return configured;
    }

    /** The first admin's password, checked in production before Liquibase creates the admin. */
    public static void assertAdminPasswordSafe(String password) {
        String action = "Set ADMIN_PASSWORD to a password of at least " + MIN_ADMIN_PASSWORD_LENGTH
            + " characters before the first start. It is used once, to create the admin; change it later on the profile page.";
        if (password == null || password.isBlank()) {
            throw new UnsafeConfigurationException("ADMIN_PASSWORD", "it is not set.", action);
        }
        if (KNOWN_ADMIN_PASSWORDS.contains(password.trim().toLowerCase(Locale.ROOT))) {
            throw new UnsafeConfigurationException("ADMIN_PASSWORD", "it is a default or example value.", action);
        }
        if (password.length() < MIN_ADMIN_PASSWORD_LENGTH) {
            throw new UnsafeConfigurationException("ADMIN_PASSWORD",
                "it is shorter than " + MIN_ADMIN_PASSWORD_LENGTH + " characters.", action);
        }
    }

    private static String randomKey() {
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
