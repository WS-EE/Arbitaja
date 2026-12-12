package com.arbitaja.backend.pam.core.domain.model;

import lombok.*;

/**
 * A permission: one operation on one object type, identified by a stable {@code key}
 * ({@code OPERATION_OBJECT}). Permissions are defined by the code and inserted by Liquibase.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString
public class Permission {

    private Integer id;

    @NonNull
    private String name;

    @NonNull
    private String key;

    /** The operation, e.g. {@code view}, {@code manage}, {@code record}. */
    private String operation;

    /** The object type, e.g. {@code user}, {@code competition}, {@code scoring_result}. */
    private String objectType;

    /** Whether a role assigned within one competition may grant it. */
    private boolean scopable;

    private String description;
}
