package com.arbitaja.backend.scoring.core.domain.model.builtin;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;

/** The two secrets of an SSH login (spec 0042), kept only as files on the agent's volume. */
public enum SecretKind {
    PRIVATE_KEY("private_key"),
    PASSWORD("password");

    public static final int MAX_PASSWORD_LENGTH = 1024;

    private final String value;

    SecretKind(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static SecretKind of(String value) {
        for (SecretKind kind : values()) {
            if (kind.value.equals(value)) {
                return kind;
            }
        }
        throw new ValidationException("kind: must be private_key or password");
    }

    /**
     * Checks a secret and returns what Arbitaja keeps of it: a private key's fingerprint, or null for a password.
     * The secret itself is never returned, logged or stored outside its file.
     */
    public String check(String secret) {
        if (this == PRIVATE_KEY) {
            return SshPrivateKey.fingerprint(secret);
        }
        if (secret == null || secret.isEmpty()) {
            throw new ValidationException("password: type the password");
        }
        if (secret.length() > MAX_PASSWORD_LENGTH) {
            throw new ValidationException("password: at most " + MAX_PASSWORD_LENGTH + " characters");
        }
        if (secret.chars().anyMatch(c -> c == '\n' || c == '\r' || c == 0)) {
            throw new ValidationException("password: one line, without line breaks");
        }
        return null;
    }
}
