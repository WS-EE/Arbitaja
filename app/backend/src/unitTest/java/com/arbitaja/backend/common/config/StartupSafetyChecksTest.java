package com.arbitaja.backend.common.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StartupSafetyChecksTest {

    private static final String GOOD_KEY = "k".repeat(StartupSafetyChecks.MIN_REMEMBER_ME_KEY_LENGTH);

    @ParameterizedTest
    @ValueSource(strings = {"", "/", "relative", "/docs/", "/docs//json", "/./docs", "/a/..", "/a/../b",
        "/**", "/openapi,/v2/user", "/v2/user", "/api/health", "/swagger", "/swagger-ui/index.html", "/logout"})
    void docsCannotExposeOtherRoutes(String path) {
        assertThrows(UnsafeConfigurationException.class, () -> StartupSafetyChecks.assertApiDocsPathSafe(path));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api-docs", "/openapi", "/specs/v1.2/api_docs~test"})
    void acceptsLiteralDocsPaths(String path) {
        StartupSafetyChecks.assertApiDocsPathSafe(path);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "somesecret", "ChangeMeToARandomSecret", "short-but-random-31-characters!"})
    void productionRefusesAMissingKnownOrShortRememberMeKey(String key) {
        UnsafeConfigurationException ex = assertThrows(UnsafeConfigurationException.class,
            () -> StartupSafetyChecks.rememberMeKey(key, AppEnvironment.PRODUCTION));
        assertEquals("APP_REMEMBER_ME_KEY", ex.getSetting());
        assertTrue(ex.getAction().contains("openssl rand"));
    }

    @Test
    void productionAcceptsALongUnknownKey() {
        assertEquals(GOOD_KEY, StartupSafetyChecks.rememberMeKey(GOOD_KEY, AppEnvironment.PRODUCTION));
    }

    @Test
    void devAndTestUseARandomKeyWhenNoneIsSet() {
        String first = StartupSafetyChecks.rememberMeKey("", AppEnvironment.DEV);
        String second = StartupSafetyChecks.rememberMeKey(null, AppEnvironment.TEST);
        assertTrue(first.length() >= StartupSafetyChecks.MIN_REMEMBER_ME_KEY_LENGTH);
        assertNotEquals(first, second);
    }

    @Test
    void devKeepsAWeakKeyItWasGiven() {
        assertEquals("somesecret", StartupSafetyChecks.rememberMeKey("somesecret", AppEnvironment.DEV));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "admin", "Arbitaja", "123", "elevenchars"})
    void weakAdminPasswordsAreRefused(String password) {
        UnsafeConfigurationException ex = assertThrows(UnsafeConfigurationException.class,
            () -> StartupSafetyChecks.assertAdminPasswordSafe(password));
        assertEquals("ADMIN_PASSWORD", ex.getSetting());
    }

    @Test
    void aTwelveCharacterAdminPasswordIsAccepted() {
        StartupSafetyChecks.assertAdminPasswordSafe("twelve-chars");
    }

    @Test
    void unknownEnvironmentIsRefusedNotTreatedAsDev() {
        assertThrows(UnsafeConfigurationException.class, () -> AppEnvironment.parse("prod"));
        assertEquals(AppEnvironment.PRODUCTION, AppEnvironment.parse(" Production "));
        assertEquals(AppEnvironment.DEV, AppEnvironment.parse("dev"));
    }

    @Test
    void failureAnalyzerNamesTheSettingAndTheFix() {
        var analysis = new UnsafeConfigurationFailureAnalyzer().analyze(new RuntimeException(
            new UnsafeConfigurationException("ADMIN_PASSWORD", "it is not set.", "Set ADMIN_PASSWORD.")));
        assertTrue(analysis.getDescription().contains("ADMIN_PASSWORD"));
        assertTrue(analysis.getAction().contains("docs/operations/configuration.md"));
    }
}
