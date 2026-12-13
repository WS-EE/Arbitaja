package com.arbitaja.backend.pam.adapter.in.web.signup.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Email;
import com.arbitaja.backend.pam.adapter.in.web.user.dto.request.UpdateUserRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * DTO for signup requests.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString
public class SignupRequest {

    @NotBlank
    @NotNull
    @Pattern(regexp = UpdateUserRequest.USERNAME_PATTERN, message = UpdateUserRequest.USERNAME_RULE)
    private String username;

    @NotBlank
    @NotNull
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @ToString.Exclude
    private String password;

    @NotNull
    @JsonProperty("full_name")
    @Size(min = 1, max = 100)
    private String fullName;

    @NotBlank
    @Email
    @Size(max = 254)
    private String email;

    @JsonProperty("school_id")
    private Integer schoolId;
}


