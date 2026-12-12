package com.arbitaja.backend.pam.adapter.in.web.role.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;


public record CreateRoleRequest(
    @NotBlank
    String name,
    @Size(max = 500)
    String description,
    List<Integer> permissionIds,
    @JsonProperty("assignable_scope")
    @Schema(description = "Where the role may be assigned: global, competition or any. Leave out to keep the current "
        + "scope (global for a new role). A competition-only role can hold only scopable permissions.",
        allowableValues = {"global", "competition", "any"})
    String assignableScope
) {

    public CreateRoleRequest(String name, String description, List<Integer> permissionIds) {
        this(name, description, permissionIds, null);
    }
}
