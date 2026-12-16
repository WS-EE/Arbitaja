package com.arbitaja.backend.scoring.core.application.builtin;

import com.arbitaja.backend.scoring.core.domain.model.builtin.SshPrivateKey;
import com.arbitaja.backend.scoring.core.port.in.builtin.ManageBuiltinAgentUseCase.LearnedKey;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentFilesPort;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * The host keys the built-in agent learned for a competition under accept-new (spec 0042): its
 * {@code known_hosts-<competition id>} on the agent's state volume, which the backend only reads.
 */
final class LearnedHostKeys {

    private LearnedHostKeys() {
    }

    static List<LearnedKey> read(BuiltinAgentFilesPort files, Integer competitionId) {
        String content = files.read(BuiltinAgentFilesPort.Area.STATE, BuiltinAgentMaintenance.hostKeysFile(competitionId))
            .map(bytes -> new String(bytes, StandardCharsets.UTF_8)).orElse("");
        List<LearnedKey> keys = new ArrayList<>();
        for (String line : content.split("\n")) {
            String[] parts = line.strip().split("\\s+");
            if (parts.length < 3 || parts[0].startsWith("#") || parts[0].startsWith("@")) {
                continue;
            }
            try {
                String fingerprint = SshPrivateKey.fingerprintOf(Base64.getDecoder().decode(parts[2]));
                for (String name : parts[0].split(",")) {
                    keys.add(new LearnedKey(name, parts[1], fingerprint));
                }
            } catch (IllegalArgumentException e) {
                // a line the agent didn't write: not a key to show
            }
        }
        return keys;
    }
}
