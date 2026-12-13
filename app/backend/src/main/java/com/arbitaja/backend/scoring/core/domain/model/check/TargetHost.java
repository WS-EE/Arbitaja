package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import lombok.Builder;
import lombok.Getter;

import java.util.regex.Pattern;

/**
 * A host each competitor has (spec 0023): an address with placeholders such as {@code 10.0.{{team}}.10}, and
 * optionally a jump host to reach it through, also with placeholders.
 */
@Getter
@Builder(toBuilder = true)
public class TargetHost {

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");

    private Integer id;
    private Integer competitionId;
    private String name;
    private String address;
    private String jumpAddress;

    public void validate() {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new ValidationException("name: 1 to 64 letters, digits, '.', '-' or '_'");
        }
        if (address == null || address.isBlank() || address.length() > 255) {
            throw new ValidationException("address: is required, at most 255 characters");
        }
        if (jumpAddress != null && jumpAddress.length() > 255) {
            throw new ValidationException("jump_address: at most 255 characters");
        }
    }
}
