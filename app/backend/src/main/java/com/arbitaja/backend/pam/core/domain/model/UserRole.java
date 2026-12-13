package com.arbitaja.backend.pam.core.domain.model;

import lombok.*;

import java.sql.Timestamp;
import java.time.Instant;

/**
 * Domain entity representing a User-Role association.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@RequiredArgsConstructor
@Builder
@EqualsAndHashCode(of = {"user", "role"})
@ToString
public class UserRole {

    private Integer id;

    @NonNull
    private User user;

    @NonNull
    private Role role;

    private Timestamp createdAt;

    /**
     * Factory method to create new UserRole
     */
    public static UserRole createNew(@NonNull User user, @NonNull Role role, @NonNull Instant at) {
        return UserRole.builder()
            .user(user)
            .role(role)
            .createdAt(Timestamp.from(at))
            .build();
    }
}
