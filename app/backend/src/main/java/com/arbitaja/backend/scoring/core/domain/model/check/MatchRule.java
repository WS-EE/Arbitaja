package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.google.re2j.PatternSyntaxException;

import java.util.Map;
import java.util.Optional;

/**
 * How a check's output becomes pass or fail (spec 0023). The agent matches; Arbitaja fills placeholders and,
 * for {@code wildcard} and {@code regex}, builds the RE2 pattern the agent runs, so filled-in values match
 * literally and no agent has to escape anything.
 */
public enum MatchRule {
    /** Exit status 0 passes. */
    EXIT_CODE("exit_code"),
    /** The trimmed standard output equals the expected output. */
    EXACT("exact"),
    /** The standard output contains the expected output. */
    CONTAINS("contains"),
    /** The trimmed standard output matches, where {@code *} is any text and {@code ?} one character. */
    WILDCARD("wildcard"),
    /** The standard output matches an RE2 expression, anywhere unless anchored. */
    REGEX("regex");

    private static final String RE2_SPECIAL = "\\.+*?()|[]{}^$";

    private final String value;

    MatchRule(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static MatchRule of(String value) {
        for (MatchRule rule : values()) {
            if (rule.value.equals(value)) {
                return rule;
            }
        }
        throw new ValidationException("match_rule: must be one of exit_code, exact, contains, wildcard, regex");
    }

    public boolean needsExpectedOutput() {
        return this != EXIT_CODE;
    }

    /** Whether the agent matches with a pattern Arbitaja builds. */
    public boolean usesPattern() {
        return this == WILDCARD || this == REGEX;
    }

    /**
     * The RE2 pattern for one competitor: for {@code regex} the expression with values escaped, for
     * {@code wildcard} an anchored pattern ({@code (?s)^…$}). Empty for the other rules or a missing variable.
     */
    public Optional<String> pattern(String expectedOutput, Map<String, String> variables) {
        return switch (this) {
            case REGEX -> Placeholders.fill(expectedOutput, variables, MatchRule::quote);
            case WILDCARD -> Placeholders.transform(expectedOutput, variables, MatchRule::wildcardToRegex, MatchRule::quote)
                .map(body -> "(?s)^" + body + "$");
            default -> Optional.empty();
        };
    }

    /**
     * Refuses an expected output the agent can't use, when the check is saved: missing for a rule that needs
     * one, or a pattern RE2 (Go's regexp) can't compile, such as a lookaround or a backreference.
     */
    public void validate(String expectedOutput) {
        if (!needsExpectedOutput()) {
            return;
        }
        if (expectedOutput == null || expectedOutput.isEmpty()) {
            throw new ValidationException("expected_output: is required for the match rule " + value);
        }
        if (!usesPattern()) {
            return;
        }
        // Every placeholder becomes a literal, as when the assignment is built.
        Map<String, String> sample = new java.util.HashMap<>();
        Placeholders.names(expectedOutput).forEach(name -> sample.put(name, "x"));
        String pattern = pattern(expectedOutput, sample).orElseThrow();
        try {
            com.google.re2j.Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            throw new ValidationException("expected_output: not a valid RE2 pattern (" + e.getDescription()
                + "). Lookarounds and backreferences aren't supported.");
        }
    }

    /** A value that matches itself literally in RE2. */
    static String quote(String value) {
        StringBuilder quoted = new StringBuilder(value.length() + 8);
        for (char c : value.toCharArray()) {
            if (RE2_SPECIAL.indexOf(c) >= 0) {
                quoted.append('\\');
            }
            quoted.append(c);
        }
        return quoted.toString();
    }

    /** Wildcard text as RE2: {@code *} any text, {@code ?} one character, the rest literal. */
    static String wildcardToRegex(String text) {
        StringBuilder regex = new StringBuilder();
        for (char c : text.toCharArray()) {
            switch (c) {
                case '*' -> regex.append(".*");
                case '?' -> regex.append('.');
                default -> regex.append(quote(String.valueOf(c)));
            }
        }
        return regex.toString();
    }
}
