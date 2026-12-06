package com.arbitaja.backend.pam.adapter.in.web.role.dto.request;

import jakarta.validation.constraints.NotBlank;

import java.util.List;


public record CreateRoleRequest(
    @NotBlank
    String name,
    List<Integer> permissionIds
) {
}

