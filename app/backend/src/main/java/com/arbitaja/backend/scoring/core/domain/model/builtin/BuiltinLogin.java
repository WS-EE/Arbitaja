package com.arbitaja.backend.scoring.core.domain.model.builtin;

import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

/**
 * One SSH login of the Server Built-in Agent (spec 0042): the server's ({@code competitionId} null) or a
 * competition's; its default ({@code targetHostId} null) or a target host's; for the target or its jump host.
 * Its secrets are only named here: a generated file name on the agent's volume and, for a key, its fingerprint.
 */
@Getter
@Builder(toBuilder = true)
public class BuiltinLogin {

    private Integer id;
    private Integer competitionId;
    private Integer targetHostId;
    private String targetHostName;
    private boolean jump;
    private String user;
    private Integer port;
    private String keyFile;
    private String keyFingerprint;
    private Instant keySetAt;
    private String keySetBy;
    private String passwordFile;
    private Instant passwordSetAt;
    private String passwordSetBy;

    public boolean hasKey() {
        return keyFile != null;
    }

    public boolean hasPassword() {
        return passwordFile != null;
    }

    /** Nothing set: the row can go. */
    public boolean isEmpty() {
        return (user == null || user.isBlank()) && port == null && !hasKey() && !hasPassword();
    }
}
