package com.arbitaja.backend.pam.core.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * The secret of a personal API key: {@code arb_} plus 32 random bytes in base64url. The key
 * has 256 bits of entropy, so a fast hash (SHA-256) is enough to store it; a slow password
 * hash would only slow down every score request.
 */
public record ApiKeySecret(String value) {

    public static final String PREFIX = "arb_";
    /** Characters of the key kept for lists: the prefix and 8 random characters. */
    public static final int DISPLAY_LENGTH = PREFIX.length() + 8;

    private static final SecureRandom RANDOM = new SecureRandom();

    public static ApiKeySecret generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return new ApiKeySecret(PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    public String hash() {
        return hash(value);
    }

    public String displayPrefix() {
        return value.substring(0, Math.min(DISPLAY_LENGTH, value.length()));
    }

    /** Lower-case hex SHA-256 of the key, as stored in {@code api_key.key_hash}. */
    public static String hash(String key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    @Override
    public String toString() {
        return "ApiKeySecret[" + displayPrefix() + "…]";
    }
}
