package com.arbitaja.backend.pam.core.domain.model;

/**
 * What an API key works for (decisions/0020.*): a personal key ({@code score}) only on
 * {@code POST /v2/scoring/history}, an agent key ({@code agent}) only on {@code /v2/scoring/agent/**}
 * (spec 0023). Stored in {@code api_key.kind} by {@link #value()}.
 */
public enum ApiKeyKind {
    SCORE("score"),
    AGENT("agent");

    private final String value;

    ApiKeyKind(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static ApiKeyKind of(String value) {
        for (ApiKeyKind kind : values()) {
            if (kind.value.equals(value)) {
                return kind;
            }
        }
        throw new IllegalArgumentException("Unknown API key kind: " + value);
    }
}
