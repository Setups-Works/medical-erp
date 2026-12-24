package com.setupsworks.marunthagam.modules.audit.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The server key behind signed anchors (SEC-01) and stream secrets (ADM-18). Keys come from the environment
 * ({@code meno.audit.keyring}: {@code key-id:base64(32 bytes)} entries separated by ';', {@code meno.audit.key-id} =
 * the one used for new signatures); old ids stay readable after a rotation. A separate key per purpose is derived from
 * the master with HMAC, so a leaked stream secret says nothing about the anchor key. Nothing is signed without a key.
 */
@Component
public final class AuditKeys {

    private static final int KEY_BYTES = 32;

    private final Map<String, byte[]> keys;
    private final String keyId;

    AuditKeys(@Value("${meno.audit.keyring:}") String keyring, @Value("${meno.audit.key-id:}") String keyId) {
        this.keys = parse(keyring);
        this.keyId = keyId == null ? "" : keyId.trim();
    }

    /** True when new signatures can be made (a current key id that is in the ring). */
    public boolean available() {
        return !keyId.isEmpty() && keys.containsKey(keyId);
    }

    public String keyId() {
        return keyId;
    }

    public boolean knows(String kid) {
        return keys.containsKey(kid);
    }

    /** A purpose-specific key for {@code message}: HMAC(HMAC(master, purpose), message). */
    public Optional<byte[]> derive(String kid, String purpose, String message) {
        byte[] master = keys.get(kid);
        if (master == null) {
            return Optional.empty();
        }
        return Optional.of(hmac(hmac(master, "meno-audit:" + purpose), message));
    }

    public static byte[] hmac(byte[] key, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is unavailable", e);
        }
    }

    public static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }

    private static Map<String, byte[]> parse(String keyring) {
        Map<String, byte[]> result = new LinkedHashMap<>();
        if (keyring == null) {
            return result;
        }
        for (String pair : keyring.split(";")) {
            int colon = pair.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            try {
                byte[] key = Base64.getDecoder().decode(pair.substring(colon + 1).trim());
                if (key.length == KEY_BYTES) {
                    result.put(pair.substring(0, colon).trim(), key);
                }
            } catch (IllegalArgumentException e) {
                // not base64: ignored, so signing fails closed instead of using a bad key
            }
        }
        return result;
    }
}
