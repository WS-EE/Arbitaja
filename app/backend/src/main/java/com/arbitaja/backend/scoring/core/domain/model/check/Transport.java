package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;

/** How a check reaches its target (spec 0023): on the agent host, or over SSH on the target host. */
public enum Transport {
    LOCAL("local"), SSH("ssh");

    private final String value;

    Transport(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static Transport of(String value) {
        for (Transport transport : values()) {
            if (transport.value.equals(value)) {
                return transport;
            }
        }
        throw new ValidationException("transport: must be local or ssh");
    }
}
