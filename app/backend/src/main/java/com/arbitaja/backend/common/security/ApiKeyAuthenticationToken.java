package com.arbitaja.backend.common.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;

import java.util.List;

/**
 * A personal API key (spec 0005). Before authentication it carries only the secret from
 * {@code X-API-KEY}; afterwards the key's user, the key id and its competition limit. It has no
 * granted authorities: what the key may do is decided by CheckAccess for its user.
 *
 * <p>Lives in {@code common} so the security chain and the scoring module can read it without
 * depending on PAM, which owns users and keys and authenticates the secret.</p>
 */
public class ApiKeyAuthenticationToken extends AbstractAuthenticationToken {

    private final transient String secret;
    private final String username;
    private final Integer keyId;
    private final Integer userId;
    private final Integer competitionLimit;
    /** {@link #KIND_SCORE} or {@link #KIND_AGENT} (decisions/0020.*, spec 0023). */
    private final String kind;

    public static final String KIND_SCORE = "score";
    public static final String KIND_AGENT = "agent";

    private ApiKeyAuthenticationToken(String secret, String username, Integer keyId, Integer userId,
                                      Integer competitionLimit, String kind, boolean authenticated) {
        super(List.of());
        this.secret = secret;
        this.username = username;
        this.keyId = keyId;
        this.userId = userId;
        this.competitionLimit = competitionLimit;
        this.kind = kind;
        super.setAuthenticated(authenticated);
    }

    public static ApiKeyAuthenticationToken unauthenticated(String secret) {
        return new ApiKeyAuthenticationToken(secret, null, null, null, null, null, false);
    }

    public static ApiKeyAuthenticationToken authenticated(String username, Integer keyId, Integer userId,
                                                          Integer competitionLimit, String kind) {
        return new ApiKeyAuthenticationToken(null, username, keyId, userId, competitionLimit, kind, true);
    }

    /** A personal key ({@code score}), for tests and callers that predate agent keys. */
    public static ApiKeyAuthenticationToken authenticated(String username, Integer keyId, Integer userId,
                                                          Integer competitionLimit) {
        return authenticated(username, keyId, userId, competitionLimit, KIND_SCORE);
    }

    @Override
    public Object getCredentials() {
        return secret;
    }

    @Override
    public Object getPrincipal() {
        return username;
    }

    @Override
    public String getName() {
        return username;
    }

    public Integer getKeyId() {
        return keyId;
    }

    public Integer getUserId() {
        return userId;
    }

    /** The only competition the key may record in, or {@code null} for any. */
    public Integer getCompetitionLimit() {
        return competitionLimit;
    }

    /** {@code score} (personal) or {@code agent}. */
    public String getKind() {
        return kind;
    }

    @Override
    public void setAuthenticated(boolean authenticated) {
        if (authenticated) {
            throw new IllegalArgumentException("Use ApiKeyAuthenticationToken.authenticated(...)");
        }
        super.setAuthenticated(false);
    }

    @Override
    public boolean equals(Object other) {
        return super.equals(other);
    }

    @Override
    public int hashCode() {
        return super.hashCode();
    }
}
