package com.setupsworks.meno.modules.platform.domain;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.LinkedHashMap;
import java.util.Map;

/** A pretend hardware key for tests: makes real WebAuthn answers (ES256, "none" attestation). */
public final class SoftwareKey {

    public final byte[] credentialId = new byte[32];
    private final KeyPair pair;
    private final String rpId;
    private final String origin;
    private long counter;

    public SoftwareKey(String rpId, String origin) throws Exception {
        new SecureRandom().nextBytes(credentialId);
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        this.pair = g.generateKeyPair();
        this.rpId = rpId;
        this.origin = origin;
    }

    public record Created(String clientDataJSON, String attestationObject) {
    }

    public record Signed(String credentialId, String clientDataJSON, String authenticatorData, String signature) {
    }

    private static String clientData(String type, String challenge, String origin) {
        return "{\"type\":\"" + type + "\",\"challenge\":\"" + challenge + "\",\"origin\":\"" + origin + "\",\"crossOrigin\":false}";
    }

    private byte[] authData(boolean attested, boolean present, String rp) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(WebAuthn.sha256(rp.getBytes(StandardCharsets.UTF_8)));
        out.write((present ? 0x01 : 0) | (attested ? 0x40 : 0));
        out.writeBytes(ByteBuffer.allocate(4).putInt((int) counter).array());
        if (attested) {
            out.writeBytes(new byte[16]);
            out.writeBytes(ByteBuffer.allocate(2).putShort((short) credentialId.length).array());
            out.writeBytes(credentialId);
            ECPublicKey pub = (ECPublicKey) pair.getPublic();
            Map<Object, Object> cose = new LinkedHashMap<>();
            cose.put(1L, 2L);
            cose.put(3L, -7L);
            cose.put(-1L, 1L);
            cose.put(-2L, fixed(pub.getW().getAffineX().toByteArray()));
            cose.put(-3L, fixed(pub.getW().getAffineY().toByteArray()));
            out.writeBytes(cbor(cose));
        }
        return out.toByteArray();
    }

    private static byte[] fixed(byte[] raw) {
        byte[] out = new byte[32];
        int n = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - n, out, 32 - n, n);
        return out;
    }

    public Created create(String challenge) {
        return create(challenge, origin, rpId, true);
    }

    public Created create(String challenge, String forOrigin, String forRp, boolean present) {
        Map<Object, Object> att = new LinkedHashMap<>();
        att.put("fmt", "none");
        att.put("attStmt", new LinkedHashMap<>());
        att.put("authData", authData(true, present, forRp));
        return new Created(WebAuthn.b64(clientData("webauthn.create", challenge, forOrigin).getBytes(StandardCharsets.UTF_8)),
                WebAuthn.b64(cbor(att)));
    }

    public Signed sign(String challenge) throws Exception {
        return sign(challenge, origin, true, 1);
    }

    /** {@code step} moves the counter; 0 repeats the last value (a cloned key). */
    public Signed sign(String challenge, String forOrigin, boolean present, int step) throws Exception {
        counter += step;
        byte[] data = clientData("webauthn.get", challenge, forOrigin).getBytes(StandardCharsets.UTF_8);
        byte[] auth = authData(false, present, rpId);
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(pair.getPrivate());
        ByteArrayOutputStream signed = new ByteArrayOutputStream();
        signed.writeBytes(auth);
        signed.writeBytes(WebAuthn.sha256(data));
        s.update(signed.toByteArray());
        return new Signed(WebAuthn.b64(credentialId), WebAuthn.b64(data), WebAuthn.b64(auth), WebAuthn.b64(s.sign()));
    }

    public byte[] publicKey() {
        return pair.getPublic().getEncoded();
    }

    /** Minimal CBOR writer for the test shapes. */
    static byte[] cbor(Object o) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(out, o);
        return out.toByteArray();
    }

    private static void head(ByteArrayOutputStream out, int major, long value) {
        if (value < 24) {
            out.write((major << 5) | (int) value);
        } else if (value < 256) {
            out.write((major << 5) | 24);
            out.write((int) value);
        } else {
            out.write((major << 5) | 25);
            out.write((int) (value >> 8));
            out.write((int) value);
        }
    }

    private static void write(ByteArrayOutputStream out, Object o) {
        if (o instanceof Long l) {
            if (l >= 0) {
                head(out, 0, l);
            } else {
                head(out, 1, -1 - l);
            }
        } else if (o instanceof byte[] b) {
            head(out, 2, b.length);
            out.writeBytes(b);
        } else if (o instanceof String s) {
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            head(out, 3, b.length);
            out.writeBytes(b);
        } else if (o instanceof Map<?, ?> m) {
            head(out, 5, m.size());
            m.forEach((k, v) -> {
                write(out, k);
                write(out, v);
            });
        } else {
            throw new IllegalArgumentException(String.valueOf(o));
        }
    }
}
