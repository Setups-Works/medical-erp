package com.setupsworks.marunthagam.modules.subscription.domain;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * {@code key_hash = HMAC-SHA256(pepper, canonical key)} (LICENSING.md section 3). The pepper is a secret from the
 * environment ({@code meno.subscription.license.key-pepper}: base64 of at least 32 random bytes), never in git. A
 * database leak therefore leaks no usable key. Without a pepper nothing can be issued or activated (503): there is no
 * fallback. Changing the pepper makes every key already issued unusable, so it is set once and kept.
 * The issuing page (LIC-02) hashes with {@link #hash(String)} and stores {@code last4} next to it.
 */
@Component
public class LicenseKeyHasher {

    private static final int MIN_PEPPER_BYTES = 32;

    private final byte[] pepper;

    public LicenseKeyHasher(@Value("${meno.subscription.license.key-pepper:}") String pepper) {
        this.pepper = decode(pepper);
    }

    public boolean configured() {
        return pepper != null;
    }

    /** The hash of a canonical key (from {@link LicenseKeyCodec#parse}); 503 when no pepper is configured. */
    public byte[] hash(String canonicalKey) {
        if (pepper == null) {
            throw notConfigured();
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pepper, "HmacSHA256"));
            return mac.doFinal(canonicalKey.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("License key hashing failed", e);
        }
    }

    /** First 8 hex characters of a hash: enough to correlate attempts, useless for finding the key. */
    public static String fingerprint(byte[] hash) {
        return HexFormat.of().formatHex(hash, 0, 4);
    }

    public static MarunthagamException notConfigured() {
        return new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "SUBSCRIPTION_LICENSE_NOT_CONFIGURED",
                "License activation isn't set up yet. Contact Marunthagam support.");
    }

    private static byte[] decode(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(value.trim());
            return bytes.length >= MIN_PEPPER_BYTES ? bytes : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
