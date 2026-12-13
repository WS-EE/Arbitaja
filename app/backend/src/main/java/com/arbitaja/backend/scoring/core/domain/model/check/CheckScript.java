package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import lombok.Builder;
import lombok.Getter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * The commands a check runs (spec 0023), shared by several checks of a competition. Its SHA-256 goes into the
 * audit log, so a changed script can be traced.
 */
@Getter
@Builder(toBuilder = true)
public class CheckScript {

    public static final int MAX_BODY_BYTES = 64 * 1024;

    private Integer id;
    private Integer competitionId;
    private String name;
    private Interpreter interpreter;
    private String body;
    private String sha256;

    public void validate() {
        if (name == null || name.isBlank() || name.length() > 255) {
            throw new ValidationException("name: is required, at most 255 characters");
        }
        if (body == null || body.isEmpty()) {
            throw new ValidationException("body: is required");
        }
        if (body.getBytes(StandardCharsets.UTF_8).length > MAX_BODY_BYTES) {
            throw new ValidationException("body: at most 64 KB");
        }
    }

    public static String sha256Of(String body) {
        try {
            return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
