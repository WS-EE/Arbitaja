package com.arbitaja.backend.pam.adapter.in.web.user.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.*;

/**
 * DTO for user update requests.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString
public class UpdateUserRequest {

    @Pattern(regexp = "^[a-zA-Z0-9._-]+$")
    private String username;

    @JsonProperty("full_name")
    private String fullName;

    @NotBlank
    @Email
    private String email;

    @JsonProperty("school_id")
    private Integer schoolId;

    /** Only users with MANAGE_USERS may change it; leave it out to keep the current value. */
    @JsonProperty("login_enabled")
    private Boolean loginEnabled;
}


