package com.arbitaja.backend.scoring.core.domain.model.builtin;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A host key entered by hand for a competition (spec 0042), as a line of the agent's trusted known_hosts:
 * {@code <host name> <type> <Base64>}. The host name is as the agent names hosts: the address for port 22,
 * {@code [address]:port} otherwise, and {@code jump/target} behind a jump host; {@code *} and {@code ?} match.
 */
public record SshHostKey(String hostName, String keyType, String keyData, String fingerprint) {

    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9._:\\[\\]/*?!-]{1,255}");
    private static final Set<String> TYPES = Set.of("ssh-ed25519", "ssh-rsa", "ecdsa-sha2-nistp256",
        "ecdsa-sha2-nistp384", "ecdsa-sha2-nistp521", "sk-ssh-ed25519@openssh.com",
        "sk-ecdsa-sha2-nistp256@openssh.com");

    /** {@code key} is a public key line, {@code <type> <Base64> [comment]}, as in a .pub file or ssh-keyscan's output. */
    public static SshHostKey parse(String hostName, String key) {
        String host = hostName == null ? "" : hostName.strip();
        if (!HOST.matcher(host).matches()) {
            throw new ValidationException("host_name: an address or host name as the agent connects to it, such as "
                + "10.0.0.5, [10.0.0.5]:2222 or jump.example/10.0.0.5; no spaces or commas");
        }
        String[] parts = key == null ? new String[0] : key.strip().split("\\s+");
        if (parts.length >= 3 && !TYPES.contains(parts[0]) && TYPES.contains(parts[1])) {
            // A known_hosts or ssh-keyscan line: skip its own host names.
            parts = Arrays.copyOfRange(parts, 1, parts.length);
        }
        if (parts.length < 2 || !TYPES.contains(parts[0])) {
            throw new ValidationException("key: a public host key such as 'ssh-ed25519 AAAA…' (ssh-keyscan prints them)");
        }
        byte[] blob;
        try {
            blob = Base64.getDecoder().decode(parts[1]);
            ByteBuffer in = ByteBuffer.wrap(blob);
            int length = in.getInt();
            byte[] type = new byte[length];
            in.get(type);
            if (!parts[0].equals(new String(type, StandardCharsets.US_ASCII))) {
                throw new IllegalArgumentException("type");
            }
        } catch (RuntimeException e) {
            throw new ValidationException("key: the key data doesn't match its type " + parts[0]);
        }
        return new SshHostKey(host, parts[0], parts[1], SshPrivateKey.fingerprintOf(blob));
    }

    /** The line for the agent's trusted known_hosts file. */
    public String line() {
        return hostName + " " + keyType + " " + keyData;
    }
}
