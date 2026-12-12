package com.arbitaja.backend.pam.adapter.in.web.user.dto.response;

import com.arbitaja.backend.pam.adapter.in.web.role.dto.response.RoleResponse;
import com.arbitaja.backend.pam.core.domain.enums.PermissionCode;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.List;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "Response for user profile data")
public class UserProfileResponse {

    @Schema(description = "User ID", example = "12345")
    @NotNull
    private Integer id;

    @Schema(description = "Username of the user", example = "john_doe")
    @NotNull
    private String username;

    @NotNull
    @Schema(description = "Every role the user holds, globally or in a competition, once each. Where each applies, and who granted it: GET /v2/user/{id}/roles")
    private List<RoleResponse> roles;

    @NotNull
    @JsonProperty("login_enabled")
    @Schema(description = "false: the user can't log in with a password (script accounts); personal API keys still work")
    private boolean loginEnabled = true;

    @Schema(description = "The permission keys the user holds globally: their global roles' keys and those of every role below them in the hierarchy (competition roles don't count). Keys per competition, and those of the session's active roles: GET /v2/user/me/session")
    @NotNull
    private Set<PermissionCode> permissions;

    @Schema(description = "Personal data of the user")
    @JsonProperty("personal_data")
    @NotNull
    private PersonalDataResponse personalData;


    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PersonalDataResponse {
        @Schema(description = "Personal data id", example = "1")
        @JsonProperty("id")
        @NotNull
        private Integer id;

        @Schema(description = "Full name of the user", example = "John Doe")
        @JsonProperty("full_name")
        private String fullName;

        @Schema(description = "Email address of the user", example = "john.doe@example.com")
        private String email;

        @Schema(description = "School details of the user")
        private SchoolResponse school;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SchoolResponse {
        @NotNull
        private Integer id;

        @Schema(description = "School name", example = "Springfield High School")
        private String name;
    }
}
