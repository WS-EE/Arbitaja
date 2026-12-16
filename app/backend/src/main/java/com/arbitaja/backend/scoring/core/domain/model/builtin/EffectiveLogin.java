package com.arbitaja.backend.scoring.core.domain.model.builtin;

import java.util.ArrayList;
import java.util.List;

/**
 * The login the built-in agent will use for a target host or its jump host (spec 0042), merged as the agent
 * merges it, from least to most specific: the server's default (only for competitions allowed to use it) <
 * the competition's default < the host's own. Each part says where it comes from; {@code missing} names what
 * is lacking, as the agent's {@code -check} does, or is null when the agent can log in.
 */
public record EffectiveLogin(String user, String userFrom, Integer port, String portFrom, String keyFingerprint,
                             String keyFrom, boolean password, String passwordFrom, String missing) {

    public static final String SERVER = "server default";
    public static final String COMPETITION = "competition default";
    public static final String HOST = "host's own";

    /** Each of the three may be null; they are applied in this order, later ones winning field by field. */
    public static EffectiveLogin merge(BuiltinLogin server, BuiltinLogin competition, BuiltinLogin host) {
        String user = null, userFrom = null, keyFingerprint = null, keyFrom = null, passwordFrom = null, portFrom = null;
        Integer port = null;
        boolean password = false;
        BuiltinLogin[] layers = {server, competition, host};
        String[] names = {SERVER, COMPETITION, HOST};
        for (int i = 0; i < layers.length; i++) {
            BuiltinLogin layer = layers[i];
            if (layer == null) {
                continue;
            }
            if (layer.getUser() != null && !layer.getUser().isBlank()) {
                user = layer.getUser();
                userFrom = names[i];
            }
            if (layer.getPort() != null) {
                port = layer.getPort();
                portFrom = names[i];
            }
            if (layer.hasKey()) {
                keyFingerprint = layer.getKeyFingerprint();
                keyFrom = names[i];
            }
            if (layer.hasPassword()) {
                password = true;
                passwordFrom = names[i];
            }
        }
        List<String> lacks = new ArrayList<>();
        if (user == null) {
            lacks.add("user");
        }
        if (keyFrom == null && !password) {
            lacks.add("private key or password");
        }
        String missing = lacks.isEmpty() ? null : "No " + String.join(" and no ", lacks);
        return new EffectiveLogin(user, userFrom, port, portFrom, keyFingerprint, keyFrom, password, passwordFrom, missing);
    }
}
