package com.arbitaja.backend.scoring.core.domain.model.builtin;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Keys are generated here, never kept as files; the fingerprints were also checked once against ssh-keygen -l. */
class SshPrivateKeyTest {

    @Test
    void rsaPkcs8KeyGivesItsSshFingerprint() throws Exception {
        KeyPair pair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        RSAPublicKey pub = (RSAPublicKey) pair.getPublic();
        byte[] blob = wire(text("ssh-rsa"), mpint(pub.getPublicExponent()), mpint(pub.getModulus()));

        assertEquals(fingerprint(blob), SshPrivateKey.fingerprint(pem("PRIVATE KEY", pair.getPrivate().getEncoded())));
    }

    @Test
    void ed25519Pkcs8KeyGivesItsSshFingerprint() throws Exception {
        KeyPair pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        byte[] x509 = pair.getPublic().getEncoded();
        byte[] raw = Arrays.copyOfRange(x509, x509.length - 32, x509.length);

        assertEquals(fingerprint(wire(text("ssh-ed25519"), bytes(raw))),
            SshPrivateKey.fingerprint(pem("PRIVATE KEY", pair.getPrivate().getEncoded())));
    }

    @Test
    void openSshKeyGivesItsFingerprint() {
        byte[] blob = wire(text("ssh-ed25519"), bytes(new byte[32]));

        assertEquals(fingerprint(blob), SshPrivateKey.fingerprint(openSsh("none", 1, blob)));
    }

    @Test
    void keysWithAPassphraseAreRefused() {
        byte[] blob = wire(text("ssh-ed25519"), bytes(new byte[32]));

        ValidationException refused = assertThrows(ValidationException.class,
            () -> SshPrivateKey.fingerprint(openSsh("aes256-ctr", 1, blob)));
        assertTrue(refused.getMessage().contains("passphrase"), refused.getMessage());
        assertThrows(ValidationException.class, () -> SshPrivateKey.fingerprint(
            "-----BEGIN RSA PRIVATE KEY-----\nProc-Type: 4,ENCRYPTED\nDEK-Info: AES-128-CBC,00\n\nAAAA\n-----END RSA PRIVATE KEY-----\n"));
    }

    @Test
    void otherTextIsRefused() {
        byte[] blob = wire(text("ssh-ed25519"), bytes(new byte[32]));
        assertThrows(ValidationException.class, () -> SshPrivateKey.fingerprint(""));
        assertThrows(ValidationException.class, () -> SshPrivateKey.fingerprint("ssh-ed25519 AAAA public key"));
        assertThrows(ValidationException.class, () -> SshPrivateKey.fingerprint(openSsh("none", 2, blob)));
        assertThrows(ValidationException.class, () -> SshPrivateKey.fingerprint(
            "-----BEGIN OPENSSH PRIVATE KEY-----\nnot base64 !!\n-----END OPENSSH PRIVATE KEY-----\n"));
        assertThrows(ValidationException.class, () -> SshPrivateKey.fingerprint("x".repeat(SshPrivateKey.MAX_LENGTH + 1)));
    }

    @Test
    void passwordsAreOneLine() {
        assertEquals(null, SecretKind.PASSWORD.check("correct horse"));
        assertThrows(ValidationException.class, () -> SecretKind.PASSWORD.check(""));
        assertThrows(ValidationException.class, () -> SecretKind.PASSWORD.check("two\nlines"));
        assertThrows(ValidationException.class, () -> SecretKind.of("token"));
    }

    // The OpenSSH format: magic, cipher, kdf, kdf options, key count, public keys, then the private section.
    private static String openSsh(String cipher, int keys, byte[] publicBlob) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("openssh-key-v1\0".getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(text(cipher));
        out.writeBytes(text(cipher.equals("none") ? "none" : "bcrypt"));
        out.writeBytes(bytes(new byte[0]));
        out.writeBytes(ByteBuffer.allocate(4).putInt(keys).array());
        for (int i = 0; i < keys; i++) {
            out.writeBytes(bytes(publicBlob));
        }
        byte[] priv = wire(ByteBuffer.allocate(8).putInt(7).putInt(7).array(), text("ssh-ed25519"), bytes(new byte[32]),
            bytes(new byte[64]), text("test"), new byte[]{1, 2, 3});
        out.writeBytes(bytes(priv));
        return "-----BEGIN OPENSSH PRIVATE KEY-----\n"
            + Base64.getMimeEncoder(70, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(out.toByteArray())
            + "\n-----END OPENSSH PRIVATE KEY-----\n";
    }

    private static String pem(String type, byte[] der) {
        return "-----BEGIN " + type + "-----\n" + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
            .encodeToString(der) + "\n-----END " + type + "-----\n";
    }

    private static String fingerprint(byte[] blob) {
        try {
            return "SHA256:" + Base64.getEncoder().withoutPadding()
                .encodeToString(MessageDigest.getInstance("SHA-256").digest(blob));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] text(String value) {
        return bytes(value.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] mpint(BigInteger value) {
        return bytes(value.toByteArray());
    }

    private static byte[] bytes(byte[] value) {
        return wire(ByteBuffer.allocate(4).putInt(value.length).array(), value);
    }

    private static byte[] wire(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }
}
