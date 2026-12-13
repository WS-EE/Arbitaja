package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MatchRuleTest {

    private static boolean matches(String pattern, String output) {
        return com.google.re2j.Pattern.compile(pattern).matcher(output).find();
    }

    @Test
    void regexValuesMatchLiterally() {
        String pattern = MatchRule.REGEX.pattern("^team{{team}}\\.ws\\.ee$", Map.of("team", "7.1+")).orElseThrow();
        assertEquals("^team7\\.1\\+\\.ws\\.ee$", pattern);
        assertTrue(matches(pattern, "team7.1+.ws.ee"));
        assertFalse(matches(pattern, "team7x11.ws.ee"));
    }

    @Test
    void wildcardBecomesAnAnchoredPatternWithLiteralValues() {
        String pattern = MatchRule.WILDCARD.pattern("Welcome to * of {{domain}}?", Map.of("domain", "a.b"))
            .orElseThrow();
        assertEquals("(?s)^Welcome to .* of a\\.b.$", pattern);
        assertTrue(matches(pattern, "Welcome to the\nsite of a.b!"));
        assertFalse(matches(pattern, "Welcome to the site of axb!"));
        assertFalse(matches(pattern, "Oh. Welcome to x of a.b!"));
    }

    @Test
    void otherRulesHaveNoPattern() {
        assertEquals(Optional.empty(), MatchRule.EXACT.pattern("x", Map.of()));
        assertEquals(Optional.empty(), MatchRule.REGEX.pattern("{{missing}}", Map.of()));
    }

    @Test
    void savingRefusesWhatGoCantCompile() {
        assertThrows(ValidationException.class, () -> MatchRule.REGEX.validate("(?=lookahead)x"));
        assertThrows(ValidationException.class, () -> MatchRule.REGEX.validate("(a)\\1"));
        assertThrows(ValidationException.class, () -> MatchRule.REGEX.validate("[unclosed"));
        assertDoesNotThrow(() -> MatchRule.REGEX.validate("(?i)^ok {{team}}$"));
        assertDoesNotThrow(() -> MatchRule.WILDCARD.validate("[{{team}}] (*)"));
    }

    @Test
    void anExpectedOutputIsRequiredExceptForExitCode() {
        assertThrows(ValidationException.class, () -> MatchRule.CONTAINS.validate(""));
        assertThrows(ValidationException.class, () -> MatchRule.EXACT.validate(null));
        assertDoesNotThrow(() -> MatchRule.EXIT_CODE.validate(null));
    }

    @Test
    void unknownRulesAreRefused() {
        assertThrows(ValidationException.class, () -> MatchRule.of("glob"));
        assertEquals(MatchRule.EXIT_CODE, MatchRule.of("exit_code"));
    }
}
