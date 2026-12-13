package com.arbitaja.backend.pam.adapter.in.web.user.dto.request;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record ChangePasswordRequest(

    String oldPassword,
    @NotNull @NotEmpty String newPassword
) {
    /** Never prints the passwords. */
    @Override
    public String toString() {
        return "ChangePasswordRequest[passwords hidden]";
    }
}
