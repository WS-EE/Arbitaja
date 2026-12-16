package com.arbitaja.backend.scoring.core.domain.model.builtin;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.spec.NamedParameterSpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A private key for the Server Built-in Agent's SSH logins (spec 0042), checked before it is written to the
 * agent's volume: an unencrypted OpenSSH or PEM key, at most 16 KB, as the agent (Go's x/crypto/ssh) reads
 * them. Keys with a passphrase are refused, because the agent can't use them. The public key's fingerprint
 * ({@code SHA256:…}, as {@code ssh-keygen -l} prints it) is what Arbitaja keeps and shows; the key itself is
 * never kept anywhere but in its file.
 */
public final class SshPrivateKey {

    public static final int MAX_LENGTH = 16 * 1024;

    private static final Pattern BLOCK = Pattern.compile(
        "-----BEGIN ([A-Z0-9 ]+)-----\\r?\\n(.*?)-----END \\1-----", Pattern.DOTALL);
    private static final byte[] OPENSSH_MAGIC = "openssh-key-v1\0".getBytes(StandardCharsets.US_ASCII);
    private static final String RSA_OID = "1.2.840.113549.1.1.1";
    private static final String EC_OID = "1.2.840.10045.2.1";
    private static final String ED25519_OID = "1.3.101.112";
    private static final Map<String, String> CURVES = Map.of(
        "1.2.840.10045.3.1.7", "nistp256", "1.3.132.0.34", "nistp384", "1.3.132.0.35", "nistp521");
    private static final String CONVERT = " Convert it to the OpenSSH format with: ssh-keygen -p -f <file>";

    private SshPrivateKey() {
    }

    /** The public key's fingerprint; refuses anything the agent couldn't log in with. */
    public static String fingerprint(String text) {
        if (text == null || text.isBlank()) {
            throw new ValidationException("private_key: paste or upload the private key");
        }
        if (text.length() > MAX_LENGTH) {
            throw new ValidationException("private_key: at most 16 KB");
        }
        String normalized = text.replace("\r\n", "\n").strip() + "\n";
        Matcher block = BLOCK.matcher(normalized);
        if (!block.find() || block.start() != 0 || !normalized.substring(block.end()).isBlank()) {
            throw new ValidationException("private_key: not a private key file (it starts with -----BEGIN … PRIVATE KEY-----)."
                + " A public key (.pub) won't do.");
        }
        String type = block.group(1);
        String body = block.group(2);
        try {
            byte[] blob = switch (type) {
                case "OPENSSH PRIVATE KEY" -> openSsh(decode(body));
                case "RSA PRIVATE KEY" -> {
                    refuseEncryptedPem(body);
                    yield rsaBlob(Der.read(decode(body)).children());
                }
                case "EC PRIVATE KEY" -> {
                    refuseEncryptedPem(body);
                    yield ecFromSec1(Der.read(decode(body)), null);
                }
                case "PRIVATE KEY" -> pkcs8(Der.read(decode(body)));
                case "ENCRYPTED PRIVATE KEY" -> throw passphrase();
                default -> throw new ValidationException("private_key: " + type.toLowerCase() + " keys aren't supported;"
                    + " use an Ed25519, ECDSA or RSA key");
            };
            return fingerprintOf(blob);
        } catch (ValidationException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ValidationException("private_key: the key is damaged or incomplete");
        }
    }

    /** {@code SHA256:} and the unpadded Base64 of the public key blob's SHA-256, as OpenSSH prints it. */
    public static String fingerprintOf(byte[] publicKeyBlob) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(publicKeyBlob);
            return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ValidationException passphrase() {
        return new ValidationException("private_key: the key has a passphrase, which the agent can't use."
            + " Remove it from a copy with: ssh-keygen -p -N '' -f <copy>");
    }

    private static void refuseEncryptedPem(String body) {
        if (body.contains("Proc-Type:") && body.contains("ENCRYPTED")) {
            throw passphrase();
        }
    }

    private static byte[] decode(String body) {
        StringBuilder base64 = new StringBuilder();
        for (String line : body.split("\n")) {
            if (!line.contains(":")) {
                base64.append(line.strip());
            }
        }
        try {
            return Base64.getDecoder().decode(base64.toString());
        } catch (IllegalArgumentException e) {
            throw new ValidationException("private_key: the key is damaged (not Base64)");
        }
    }

    // OpenSSH's own format (PROTOCOL.key): magic, cipher, kdf, kdf options, key count, public keys, private part.

    private static byte[] openSsh(byte[] data) {
        if (data.length < OPENSSH_MAGIC.length || !Arrays.equals(Arrays.copyOf(data, OPENSSH_MAGIC.length), OPENSSH_MAGIC)) {
            throw new ValidationException("private_key: the key is damaged (not an OpenSSH key)");
        }
        ByteBuffer in = ByteBuffer.wrap(data, OPENSSH_MAGIC.length, data.length - OPENSSH_MAGIC.length);
        String cipher = new String(string(in), StandardCharsets.US_ASCII);
        string(in); // kdf name
        string(in); // kdf options
        if (!"none".equals(cipher)) {
            throw passphrase();
        }
        int keys = in.getInt();
        if (keys != 1) {
            throw new ValidationException("private_key: the file holds " + keys + " keys; the agent reads one");
        }
        byte[] blob = string(in);
        if (string(in).length == 0) {
            throw new ValidationException("private_key: the key is damaged (no private part)");
        }
        String algorithm = new String(string(ByteBuffer.wrap(blob)), StandardCharsets.US_ASCII);
        if (!algorithm.startsWith("ssh-") && !algorithm.startsWith("ecdsa-sha2-") && !algorithm.startsWith("sk-")) {
            throw new ValidationException("private_key: unknown key type " + algorithm);
        }
        if (algorithm.equals("ssh-dss")) {
            throw new ValidationException("private_key: DSA keys aren't supported; use an Ed25519, ECDSA or RSA key");
        }
        return blob;
    }

    private static byte[] string(ByteBuffer in) {
        int length = in.getInt();
        if (length < 0 || length > in.remaining()) {
            throw new ValidationException("private_key: the key is damaged or incomplete");
        }
        byte[] out = new byte[length];
        in.get(out);
        return out;
    }

    // PEM keys: PKCS#1 RSA, SEC1 EC and PKCS#8 (RSA, EC, Ed25519), read with the small DER reader below.

    private static byte[] pkcs8(Der key) {
        List<Der> fields = key.children();
        String algorithm = fields.get(1).children().get(0).oid();
        Der inner = Der.read(fields.get(2).value());
        return switch (algorithm) {
            case RSA_OID -> rsaBlob(inner.children());
            case EC_OID -> ecFromSec1(inner, fields.get(1).children().get(1).oid());
            case ED25519_OID -> ed25519(inner.value(), fields);
            default -> throw new ValidationException("private_key: unsupported key algorithm " + algorithm);
        };
    }

    private static byte[] rsaBlob(List<Der> fields) {
        BigInteger modulus = fields.get(1).integer();
        BigInteger exponent = fields.get(2).integer();
        return wire(text("ssh-rsa"), mpint(exponent), mpint(modulus));
    }

    /** SEC1 ECPrivateKey: version, d, [0] curve, [1] public point. PKCS#8 gives the curve outside. */
    private static byte[] ecFromSec1(Der sec1, String outerCurve) {
        String curveOid = outerCurve;
        byte[] point = null;
        for (Der field : sec1.children()) {
            if (field.tag() == 0xa0) {
                curveOid = Der.read(field.value()).oid();
            } else if (field.tag() == 0xa1) {
                byte[] bits = Der.read(field.value()).value();
                point = Arrays.copyOfRange(bits, 1, bits.length); // the BIT STRING's unused-bits byte
            }
        }
        String curve = CURVES.get(curveOid);
        if (curve == null) {
            throw new ValidationException("private_key: unsupported EC curve; use nistp256, nistp384 or nistp521");
        }
        if (point == null) {
            throw new ValidationException("private_key: the key file doesn't include its public key." + CONVERT);
        }
        return wire(text("ecdsa-sha2-" + curve), text(curve), bytes(point));
    }

    /** PKCS#8 Ed25519: the 32-byte seed; the public key is derived from it (or read from a v2 key's [1]). */
    private static byte[] ed25519(byte[] seed, List<Der> pkcs8) {
        for (Der field : pkcs8) {
            if (field.tag() == 0x81) {
                return wire(text("ssh-ed25519"), bytes(Arrays.copyOfRange(field.value(), 1, field.value().length)));
            }
        }
        if (seed.length != 32) {
            throw new ValidationException("private_key: the key is damaged (an Ed25519 seed has 32 bytes)");
        }
        try {
            // The generator takes the private key's 32 bytes from the random source: give it the seed.
            KeyPairGenerator generator = KeyPairGenerator.getInstance("Ed25519");
            generator.initialize(NamedParameterSpec.ED25519, new FixedRandom(seed));
            byte[] encoded = generator.generateKeyPair().getPublic().getEncoded();
            return wire(text("ssh-ed25519"), bytes(Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length)));
        } catch (GeneralSecurityException e) {
            throw new ValidationException("private_key: the Ed25519 key can't be read." + CONVERT);
        }
    }

    private static final class FixedRandom extends SecureRandom {
        private final byte[] seed;

        FixedRandom(byte[] seed) {
            this.seed = seed.clone();
        }

        @Override
        public void nextBytes(byte[] out) {
            System.arraycopy(seed, 0, out, 0, Math.min(seed.length, out.length));
        }
    }

    // The SSH wire format (RFC 4251): length-prefixed strings and mpints.

    private static byte[] text(String value) {
        return bytes(value.getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] mpint(BigInteger value) {
        return bytes(value.toByteArray());
    }

    private static byte[] bytes(byte[] value) {
        return ByteBuffer.allocate(4 + value.length).putInt(value.length).put(value).array();
    }

    private static byte[] wire(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    /** A DER value: just enough of ASN.1 for private keys. */
    record Der(int tag, byte[] value) {

        static Der read(byte[] data) {
            ByteBuffer in = ByteBuffer.wrap(data);
            Der der = next(in);
            return der;
        }

        private static Der next(ByteBuffer in) {
            int tag = in.get() & 0xff;
            int length = in.get() & 0xff;
            if (length > 0x80) {
                int bytes = length - 0x80;
                if (bytes > 3) {
                    throw new IllegalArgumentException("DER length");
                }
                length = 0;
                for (int i = 0; i < bytes; i++) {
                    length = (length << 8) | (in.get() & 0xff);
                }
            } else if (length == 0x80) {
                throw new IllegalArgumentException("indefinite DER length");
            }
            byte[] value = new byte[length];
            in.get(value);
            return new Der(tag, value);
        }

        List<Der> children() {
            ByteBuffer in = ByteBuffer.wrap(value);
            java.util.ArrayList<Der> out = new java.util.ArrayList<>();
            while (in.hasRemaining()) {
                out.add(next(in));
            }
            return out;
        }

        BigInteger integer() {
            if (tag != 0x02) {
                throw new IllegalArgumentException("not an INTEGER");
            }
            return new BigInteger(value);
        }

        String oid() {
            if (tag != 0x06 || value.length == 0) {
                throw new IllegalArgumentException("not an OID");
            }
            StringBuilder out = new StringBuilder();
            out.append((value[0] & 0xff) / 40).append('.').append((value[0] & 0xff) % 40);
            long part = 0;
            for (int i = 1; i < value.length; i++) {
                part = (part << 7) | (value[i] & 0x7f);
                if ((value[i] & 0x80) == 0) {
                    out.append('.').append(part);
                    part = 0;
                }
            }
            return out.toString();
        }
    }
}
