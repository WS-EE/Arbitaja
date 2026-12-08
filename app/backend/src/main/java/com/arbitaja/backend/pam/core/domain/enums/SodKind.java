package com.arbitaja.backend.pam.core.domain.enums;

/** Static separation of duties limits assignments; dynamic limits the roles a session has active. */
public enum SodKind {
    STATIC("static"),
    DYNAMIC("dynamic");

    private final String dbValue;

    SodKind(String dbValue) {
        this.dbValue = dbValue;
    }

    public String dbValue() {
        return dbValue;
    }

    public static SodKind fromDbValue(String value) {
        for (SodKind kind : values()) {
            if (kind.dbValue.equalsIgnoreCase(value)) {
                return kind;
            }
        }
        throw new IllegalArgumentException("Unknown separation-of-duties kind: " + value + " (use static or dynamic)");
    }
}
