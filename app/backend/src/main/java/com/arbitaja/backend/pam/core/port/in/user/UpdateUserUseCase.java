package com.arbitaja.backend.pam.core.port.in.user;

import com.arbitaja.backend.pam.core.domain.model.User;
import lombok.*;

/**
 * Input port for user update operations.
 */
public interface UpdateUserUseCase {

    /**
     * Update a user's profile. Your own needs no permission (except turning off your own
     * password login); someone else's needs MANAGE_USERS and every permission they hold.
     * Renaming someone else or turning off their login ends their sessions (spec 0016).
     */
    User updateUserProfile(@NonNull UpdateUserCommand command);

    /**
     * Change a password: your own with the old password; someone else's (a reset) with
     * MANAGE_USERS and every permission they hold, which also ends their sessions. Audited.
     */
    void changePassword(@NonNull ChangePasswordCommand command);

    /**
     * Delete a user. Someone else needs every permission the user holds (spec 0016).
     *
     * @param userId ID of the user to delete
     */
    void deleteUser(@NonNull Integer userId);

    /**
     * Command for updating user profile
     */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpdateUserCommand {
        @NonNull
        private Integer userId;

        @NonNull
        private String username;

        @NonNull
        private String fullName;

        @NonNull
        private String email;

        private Integer schoolId;

        /** {@code null}: unchanged. Changing it needs MANAGE_USERS. */
        private Boolean loginEnabled;
    }

    /**
     * Command for changing password
     */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ChangePasswordCommand {
        @NonNull
        private Integer userId;

        /** Needed for your own password; ignored for a reset of someone else's. */
        private String oldPassword;

        @NonNull
        private String newPassword;
    }
}

