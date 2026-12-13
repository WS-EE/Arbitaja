package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;

import java.util.Arrays;
import java.util.stream.Collectors;

/** What runs a check script (spec 0023): Linux, Windows, or either for {@code pwsh}. Stored in {@code script.type}. */
public enum Interpreter {
    BASH("bash"), SH("sh"), PYTHON3("python3"), POWERSHELL("powershell"), CMD("cmd"), PWSH("pwsh");

    private final String value;

    Interpreter(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static Interpreter of(String value) {
        for (Interpreter interpreter : values()) {
            if (interpreter.value.equals(value)) {
                return interpreter;
            }
        }
        throw new ValidationException("interpreter: must be one of "
            + Arrays.stream(values()).map(Interpreter::value).collect(Collectors.joining(", ")));
    }
}
