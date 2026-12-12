package com.arbitaja.backend.pam.adapter.in.web.role.dto.response;

import jakarta.validation.constraints.NotNull;

public record RoleRefResponse(@NotNull Integer id, @NotNull String name) {
}
