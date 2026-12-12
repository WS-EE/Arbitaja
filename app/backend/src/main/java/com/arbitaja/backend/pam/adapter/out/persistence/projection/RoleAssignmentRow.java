package com.arbitaja.backend.pam.adapter.out.persistence.projection;

import java.sql.Timestamp;

/** One {@code user_role} row with the names the review functions show. */
public record RoleAssignmentRow(
    Integer id,
    Integer userId,
    String username,
    Integer roleId,
    String roleName,
    Integer grantedByUserId,
    String grantedByUsername,
    Timestamp createdAt,
    Integer competitionId
) {
}
