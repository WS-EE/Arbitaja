package com.arbitaja.backend.pam.core.application.user;

/** Check new passwords only. Existing accounts keep their passwords at login (decision 0040). */
final class Passwords {

    private static final int MIN_LENGTH = 8;

    private Passwords() {
    }

    static void checkNewPassword(String password) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw new IllegalArgumentException(
                "The new password must be at least " + MIN_LENGTH + " characters long");
        }
    }
}
