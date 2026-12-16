package com.arbitaja.backend.scoring.core.domain.model.builtin;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SshHostKeyAndLoginTest {

    private static final String KEY_DATA = Base64.getEncoder().encodeToString(blob());

    @Test
    void hostKeysAcceptKeyscanLinesAndRefuseMismatchedTypes() {
        SshHostKey key = SshHostKey.parse("[10.0.0.5]:2222", "10.0.0.5 ssh-ed25519 " + KEY_DATA + " comment");
        assertEquals("ssh-ed25519", key.keyType());
        assertEquals("[10.0.0.5]:2222 ssh-ed25519 " + KEY_DATA, key.line());
        assertEquals(SshPrivateKey.fingerprintOf(blob()), key.fingerprint());

        assertThrows(ValidationException.class, () -> SshHostKey.parse("host", "ssh-rsa " + KEY_DATA));
        assertThrows(ValidationException.class, () -> SshHostKey.parse("bad host", "ssh-ed25519 " + KEY_DATA));
        assertThrows(ValidationException.class, () -> SshHostKey.parse("host", "nonsense"));
    }

    @Test
    void competitionsCantTurnHostKeyCheckingOff() {
        assertNull(HostKeyChecking.ofCompetition(null));
        assertEquals(HostKeyChecking.STRICT, HostKeyChecking.ofCompetition("strict"));
        assertThrows(ValidationException.class, () -> HostKeyChecking.ofCompetition("off"));
        assertEquals(HostKeyChecking.OFF, HostKeyChecking.of("off"));
    }

    @Test
    void theMostSpecificLoginWinsFieldByField() {
        BuiltinLogin server = BuiltinLogin.builder().user("srv").port(22).keyFile("k1").keyFingerprint("SHA256:server").build();
        BuiltinLogin competition = BuiltinLogin.builder().user("comp").build();
        BuiltinLogin host = BuiltinLogin.builder().port(2222).passwordFile("p1").build();

        EffectiveLogin merged = EffectiveLogin.merge(server, competition, host);

        assertEquals("comp", merged.user());
        assertEquals(EffectiveLogin.COMPETITION, merged.userFrom());
        assertEquals(2222, merged.port());
        assertEquals(EffectiveLogin.HOST, merged.portFrom());
        assertEquals("SHA256:server", merged.keyFingerprint());
        assertEquals(EffectiveLogin.SERVER, merged.keyFrom());
        assertEquals(EffectiveLogin.HOST, merged.passwordFrom());
        assertNull(merged.missing());
    }

    @Test
    void aLoginWithoutUserOrSecretSaysWhatIsMissing() {
        EffectiveLogin none = EffectiveLogin.merge(null, null, null);
        assertEquals("No user and no private key or password", none.missing());
        assertFalse(none.password());
        assertEquals("No private key or password",
            EffectiveLogin.merge(null, BuiltinLogin.builder().user("u").build(), null).missing());
    }

    private static byte[] blob() {
        byte[] type = "ssh-ed25519".getBytes(StandardCharsets.US_ASCII);
        return ByteBuffer.allocate(4 + type.length + 4 + 32).putInt(type.length).put(type).putInt(32).put(new byte[32]).array();
    }
}
