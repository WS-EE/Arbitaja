package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * One competitor's placeholder values in one competition (spec 0023): a flat object of strings and numbers,
 * names matching {@code [a-z][a-z0-9_]*}; and the competitor's own agent, if any, which runs the checks that
 * name no agent for them.
 */
public record CompetitorVariables(Integer competitorId, String displayName, Map<String, String> values,
                                  Integer agentId) {

    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]{0,63}");
    private static final int MAX_VALUE_LENGTH = 255;

    /** Checks names and values and turns numbers into their text, as placeholders use them. */
    public static Map<String, String> normalize(Map<String, Object> raw) {
        Map<String, String> values = new LinkedHashMap<>();
        if (raw == null) {
            return values;
        }
        raw.forEach((name, value) -> {
            if (!NAME.matcher(name).matches()) {
                throw new ValidationException("variables: '" + name + "' must match [a-z][a-z0-9_]*");
            }
            String text = switch (value) {
                case String s -> s;
                case Integer i -> i.toString();
                case Long l -> l.toString();
                case Number n when n.doubleValue() == Math.rint(n.doubleValue()) -> String.valueOf(n.longValue());
                case Number n -> n.toString();
                case null, default -> throw new ValidationException(
                    "variables: '" + name + "' must be a string or a number");
            };
            if (text.length() > MAX_VALUE_LENGTH) {
                throw new ValidationException("variables: '" + name + "' is longer than " + MAX_VALUE_LENGTH);
            }
            values.put(name, text);
        });
        return values;
    }
}
