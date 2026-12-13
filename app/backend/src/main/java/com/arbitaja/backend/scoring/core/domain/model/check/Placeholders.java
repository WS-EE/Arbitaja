package com.arbitaja.backend.scoring.core.domain.model.check;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills {@code {{name}}} placeholders with a competitor's variables (spec 0023): plain names, no expressions,
 * no template engine. Used for target addresses, jump host addresses and expected outputs.
 */
public final class Placeholders {

    /** A placeholder: two braces, a variable name, two braces; spaces inside the braces are allowed. */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([a-z][a-z0-9_]*)\\s*}}");

    private Placeholders() {
    }

    /** The variable names a template uses, in order of first use. */
    public static Set<String> names(String template) {
        Set<String> names = new LinkedHashSet<>();
        if (template != null) {
            Matcher matcher = PLACEHOLDER.matcher(template);
            while (matcher.find()) {
                names.add(matcher.group(1));
            }
        }
        return names;
    }

    /** The names the template uses that the variables don't have. */
    public static Set<String> missing(String template, Map<String, String> variables) {
        Set<String> missing = new LinkedHashSet<>(names(template));
        missing.removeAll(variables.keySet());
        return missing;
    }

    /** The template with every placeholder filled in, or empty if a variable is missing. */
    public static Optional<String> fill(String template, Map<String, String> variables) {
        return fill(template, variables, UnaryOperator.identity());
    }

    /**
     * The template with every placeholder filled in, each value passed through {@code escape} first (so a
     * value matches literally inside a pattern), or empty if a variable is missing. Text outside the
     * placeholders is kept as it is.
     */
    public static Optional<String> fill(String template, Map<String, String> variables, UnaryOperator<String> escape) {
        if (template == null) {
            return Optional.empty();
        }
        if (!missing(template, variables).isEmpty()) {
            return Optional.empty();
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder filled = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(filled, Matcher.quoteReplacement(escape.apply(variables.get(matcher.group(1)))));
        }
        matcher.appendTail(filled);
        return Optional.of(filled.toString());
    }

    /**
     * Applies {@code outside} to the text between placeholders and {@code escape} to the filled-in values, so a
     * wildcard template becomes a pattern whose values match literally. Empty if a variable is missing.
     */
    public static Optional<String> transform(String template, Map<String, String> variables,
                                             UnaryOperator<String> outside, UnaryOperator<String> escape) {
        if (template == null || !missing(template, variables).isEmpty()) {
            return Optional.empty();
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder result = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            result.append(outside.apply(template.substring(last, matcher.start())));
            result.append(escape.apply(variables.get(matcher.group(1))));
            last = matcher.end();
        }
        result.append(outside.apply(template.substring(last)));
        return Optional.of(result.toString());
    }
}
