package com.arbitaja.backend.pam.core.domain.enums;

import java.util.Arrays;

/**
 * Where a role may be assigned: to the whole system, within one competition, or both
 * ({@code role.assignable_scope}).
 */
public enum RoleScope {
    GLOBAL("global"),
    COMPETITION("competition"),
    ANY("any");

    private final String dbValue;

    RoleScope(String dbValue) {
        this.dbValue = dbValue;
    }

    public String dbValue() {
        return dbValue;
    }

    public static RoleScope fromDbValue(String value) {
        return Arrays.stream(values())
            .filter(scope -> scope.dbValue.equals(value))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown role scope: " + value));
    }

    /** Whether an assignment without a competition is allowed. */
    public boolean allowsGlobal() {
        return this != COMPETITION;
    }

    /** Whether an assignment limited to one competition is allowed. */
    public boolean allowsCompetition() {
        return this != GLOBAL;
    }
}
