package com.arbitaja.backend.pam.core.domain.exception;

import org.springframework.http.HttpStatus;

/**
 * Refusals when creating personal API keys.
 */
public class ApiKeyException extends DomainException {

    private ApiKeyException(String message, HttpStatus status) {
        super(message, status);
    }

    public static ApiKeyException nameRequired() {
        return new ApiKeyException("Give the key a name, for example the script that uses it", HttpStatus.BAD_REQUEST);
    }

    public static ApiKeyException expiryInPast() {
        return new ApiKeyException("The expiry date must be in the future", HttpStatus.BAD_REQUEST);
    }

    public static ApiKeyException expiryTooLate(int maxLifetimeDays) {
        return new ApiKeyException("A key can be valid for at most " + maxLifetimeDays
            + " days (API_KEY_MAX_LIFETIME_DAYS)", HttpStatus.BAD_REQUEST);
    }

    public static ApiKeyException tooManyActiveKeys(String username, int max) {
        return new ApiKeyException("User '" + username + "' already has " + max
            + " active API keys (API_KEY_MAX_ACTIVE_PER_USER). Revoke one first.", HttpStatus.CONFLICT);
    }

    public static ApiKeyException ownerCannotRecord(String username) {
        return new ApiKeyException("User '" + username + "' can't record scores, so a key would do nothing."
            + " Give them a role with RECORD_SCORING_RESULTS (such as scorer) first.", HttpStatus.CONFLICT);
    }

    public static ApiKeyException youCannotRecord() {
        return new ApiKeyException("You need permission RECORD_SCORING_RESULTS to create API keys. If you record only in some competitions (as a judge), limit the key to one of them",
            HttpStatus.FORBIDDEN);
    }
}
