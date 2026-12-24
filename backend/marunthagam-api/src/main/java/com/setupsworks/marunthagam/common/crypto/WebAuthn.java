package com.setupsworks.marunthagam.common.crypto;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Verification of WebAuthn (FIDO2) hardware-key ceremonies for Marunthagam staff (SEC-06), with the JDK only: a small CBOR
 * reader, ES256 (ECDSA P-256) signatures, and the checks of the W3C WebAuthn spec section 7 that matter without
 * attestation: type, challenge, origin, relying-party hash, user presence and the signature counter. The attestation
 * statement is deliberately not verified (we ask for "none"): Marunthagam needs a key the person controls, not a model list.
 * Pure functions, no I/O, so every rule has a plain unit test.
 */
public final class WebAuthn {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();
    private static final int FLAG_USER_PRESENT = 0x01;
    private static final int FLAG_ATTESTED = 0x40;
    /** COSE algorithm id of ES256. */
    public static final int ALG_ES256 = -7;

    private WebAuthn() {
    }

    /** A rule of the ceremony was not met; the message is safe to show. */
    public static final class Failure extends RuntimeException {
        public Failure(String message) {
            super(message);
        }
    }

    public record NewCredential(byte[] credentialId, byte[] publicKey, long signCount) {
    }

    public static String b64(byte[] bytes) {
        return B64.encodeToString(bytes);
    }

    public static byte[] fromB64(String s) {
        try {
            return B64D.decode(s);
        } catch (IllegalArgumentException e) {
            throw new Failure("The key's answer could not be read.");
        }
    }

    /** Registration: reads the key's new credential after checking the ceremony. */
    public static NewCredential register(String clientDataB64, String attestationObjectB64, byte[] challenge, String rpId,
            Set<String> origins) {
        byte[] clientData = fromB64(clientDataB64);
        checkClientData(clientData, "webauthn.create", challenge, origins);
        Object decoded = new Cbor(fromB64(attestationObjectB64)).read();
        if (!(decoded instanceof Map<?, ?> map) || !(map.get("authData") instanceof byte[] authData)) {
            throw new Failure("The key's answer could not be read.");
        }
        checkAuthData(authData, rpId);
        if ((authData[32] & FLAG_ATTESTED) == 0 || authData.length < 55) {
            throw new Failure("The key did not send a new credential.");
        }
        long signCount = counter(authData);
        int idLength = ((authData[53] & 0xFF) << 8) | (authData[54] & 0xFF);
        int idEnd = 55 + idLength;
        if (idLength < 16 || idLength > 1023 || authData.length <= idEnd) {
            throw new Failure("The key sent a credential that is not valid.");
        }
        byte[] credentialId = Arrays.copyOfRange(authData, 55, idEnd);
        Object cose = new Cbor(Arrays.copyOfRange(authData, idEnd, authData.length)).read();
        return new NewCredential(credentialId, publicKeyFromCose(cose), signCount);
    }

    /** Sign-in: verifies the key's signature over the challenge; returns the new signature counter. */
    public static long assertion(String clientDataB64, String authenticatorDataB64, String signatureB64, byte[] challenge,
            String rpId, Set<String> origins, byte[] publicKey, long storedCount) {
        byte[] clientData = fromB64(clientDataB64);
        checkClientData(clientData, "webauthn.get", challenge, origins);
        byte[] authData = fromB64(authenticatorDataB64);
        checkAuthData(authData, rpId);
        long count = counter(authData);
        // A counter that does not move forward means the key was cloned (spec 7.2 step 21). Keys that never count stay at 0.
        if ((count != 0 || storedCount != 0) && count <= storedCount) {
            throw new Failure("This key's counter went backwards, so it may have been copied. It was not accepted.");
        }
        byte[] signed = concat(authData, sha256(clientData));
        try {
            PublicKey key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(publicKey));
            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(key);
            verifier.update(signed);
            if (!verifier.verify(fromB64(signatureB64))) {
                throw new Failure("The key's signature did not match.");
            }
        } catch (GeneralSecurityException e) {
            throw new Failure("The key's signature did not match.");
        }
        return count;
    }

    private static void checkClientData(byte[] clientData, String type, byte[] challenge, Set<String> origins) {
        JsonNode node;
        try {
            node = JSON.readTree(new String(clientData, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new Failure("The key's answer could not be read.");
        }
        if (node == null || !type.equals(node.path("type").asString(""))) {
            throw new Failure("The key's answer is for something else.");
        }
        if (!MessageDigest.isEqual(B64.encodeToString(challenge).getBytes(StandardCharsets.UTF_8),
                node.path("challenge").asString("").getBytes(StandardCharsets.UTF_8))) {
            throw new Failure("The key answered an old or different challenge. Try again.");
        }
        if (!origins.contains(node.path("origin").asString(""))) {
            throw new Failure("The key was used on a different site than Marunthagam.");
        }
    }

    private static void checkAuthData(byte[] authData, String rpId) {
        if (authData.length < 37) {
            throw new Failure("The key's answer could not be read.");
        }
        if (!MessageDigest.isEqual(Arrays.copyOfRange(authData, 0, 32), sha256(rpId.getBytes(StandardCharsets.UTF_8)))) {
            throw new Failure("The key was made for a different site than Marunthagam.");
        }
        if ((authData[32] & FLAG_USER_PRESENT) == 0) {
            throw new Failure("Touch the key to confirm.");
        }
    }

    private static long counter(byte[] authData) {
        return ByteBuffer.wrap(authData, 33, 4).getInt() & 0xFFFFFFFFL;
    }

    private static byte[] publicKeyFromCose(Object cose) {
        if (!(cose instanceof Map<?, ?> m) || !Long.valueOf(2).equals(m.get(1L)) || !Long.valueOf(ALG_ES256).equals(m.get(3L))
                || !Long.valueOf(1).equals(m.get(-1L)) || !(m.get(-2L) instanceof byte[] x) || !(m.get(-3L) instanceof byte[] y)
                || x.length != 32 || y.length != 32) {
            throw new Failure("Only ES256 security keys are supported.");
        }
        try {
            AlgorithmParameters params = AlgorithmParameters.getInstance("EC");
            params.init(new ECGenParameterSpec("secp256r1"));
            ECParameterSpec spec = params.getParameterSpec(ECParameterSpec.class);
            ECPoint point = new ECPoint(new BigInteger(1, x), new BigInteger(1, y));
            return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(point, spec)).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new Failure("The key sent a public key that is not valid.");
        }
    }

    public static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] concat(byte[] a, byte[] b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(a.length + b.length);
        out.writeBytes(a);
        out.writeBytes(b);
        return out.toByteArray();
    }

    /** The CBOR (RFC 8949) subset WebAuthn uses: integers, byte and text strings, arrays, maps, simple values. */
    static final class Cbor {

        private static final int MAX_DEPTH = 8;
        private static final int MAX_ITEMS = 64;
        private final byte[] in;
        private int pos;

        Cbor(byte[] in) {
            this.in = in;
        }

        Object read() {
            return read(0);
        }

        private Object read(int depth) {
            if (depth > MAX_DEPTH || pos >= in.length) {
                throw new Failure("The key's answer could not be read.");
            }
            int head = in[pos++] & 0xFF;
            int major = head >> 5;
            int info = head & 0x1F;
            if (major == 7) {
                return switch (info) {
                    case 20 -> Boolean.FALSE;
                    case 21 -> Boolean.TRUE;
                    case 22, 23 -> null;
                    default -> throw new Failure("The key's answer could not be read.");
                };
            }
            long value = argument(info);
            switch (major) {
                case 0:
                    return value;
                case 1:
                    return -1 - value;
                case 2:
                    return take(value);
                case 3:
                    return new String(take(value), StandardCharsets.UTF_8);
                case 4: {
                    int n = count(value);
                    List<Object> list = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) {
                        list.add(read(depth + 1));
                    }
                    return list;
                }
                case 5: {
                    int n = count(value);
                    Map<Object, Object> map = new LinkedHashMap<>();
                    for (int i = 0; i < n; i++) {
                        Object k = read(depth + 1);
                        map.put(k, read(depth + 1));
                    }
                    return map;
                }
                default:
                    throw new Failure("The key's answer could not be read.");
            }
        }

        private long argument(int info) {
            if (info < 24) {
                return info;
            }
            int bytes = switch (info) {
                case 24 -> 1;
                case 25 -> 2;
                case 26 -> 4;
                case 27 -> 8;
                default -> throw new Failure("The key's answer could not be read.");
            };
            if (pos + bytes > in.length) {
                throw new Failure("The key's answer could not be read.");
            }
            long v = 0;
            for (int i = 0; i < bytes; i++) {
                v = (v << 8) | (in[pos++] & 0xFF);
            }
            if (v < 0) {
                throw new Failure("The key's answer could not be read.");
            }
            return v;
        }

        private byte[] take(long length) {
            if (length < 0 || length > in.length - pos) {
                throw new Failure("The key's answer could not be read.");
            }
            byte[] out = Arrays.copyOfRange(in, pos, pos + (int) length);
            pos += (int) length;
            return out;
        }

        private static int count(long n) {
            if (n > MAX_ITEMS) {
                throw new Failure("The key's answer could not be read.");
            }
            return (int) n;
        }
    }
}
