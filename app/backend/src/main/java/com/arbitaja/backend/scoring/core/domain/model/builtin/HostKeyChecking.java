package com.arbitaja.backend.scoring.core.domain.model.builtin;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;

import java.util.Arrays;

/** The agent's host key checking (decisions/0029.*); {@code off} only server-wide (spec 0042). */
public enum HostKeyChecking {
    STRICT("strict"),
    ACCEPT_NEW("accept-new"),
    OFF("off");

    private final String value;

    HostKeyChecking(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    /** null for null or blank. */
    public static HostKeyChecking of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Arrays.stream(values()).filter(mode -> mode.value.equals(value)).findFirst()
            .orElseThrow(() -> new ValidationException("host_key_checking: must be strict, accept-new or off"));
    }

    /** A competition chooses strict, accept-new or the server's setting (null); off is the admins' choice. */
    public static HostKeyChecking ofCompetition(String value) {
        HostKeyChecking mode = of(value);
        if (mode == OFF) {
            throw new ValidationException("host_key_checking: a competition can choose strict or accept-new; off is a server-wide setting");
        }
        return mode;
    }
}
