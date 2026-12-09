package com.arbitaja.backend.competition.core.domain.model;

/**
 * How a competitor is named to people who may not see their personal data
 * ({@code competitor.public_display_name_type}). Same codes as scoring's copy.
 */
public enum PublicDisplayNameType {

    FULL_NAME(1),
    SCHOOL(2),
    ALIAS(3);

    private final int code;

    PublicDisplayNameType(int code) {
        this.code = code;
    }

    /** The type for a stored code; an unknown or missing code counts as ALIAS, the least revealing. */
    public static PublicDisplayNameType fromCode(Integer code) {
        if (code != null) {
            for (PublicDisplayNameType type : values()) {
                if (type.code == code) {
                    return type;
                }
            }
        }
        return ALIAS;
    }
}
