package com.setupsworks.marunthagam.modules.payment.domain;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.setupsworks.marunthagam.common.crypto.TenantKeys;
import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Envelope encryption for bank account numbers: a new AES-256 data key per row, wrapped by the configured key, both
 * bound to the business and the row (AES-GCM associated data). Without a configured key nothing can be saved or read
 * back (503): there is no plain-text fallback. Separate keys from the patient vault. Old key ids stay readable.
 */
@Component
public final class BankAccountCipher {

    private static final int NONCE_BYTES = 12;
    private static final int KEY_BYTES = 32;
    private static final int TAG_BITS = 128;

    private final Map<String, byte[]> keys;
    private final String keyId;
    private final SecureRandom random = new SecureRandom();
    private final TenantKeys tenantKeys;

    @Embeddable
    public record Sealed(@Column(name = "account_ciphertext", nullable = false) byte[] ciphertext,
            @Column(name = "account_nonce", nullable = false) byte[] nonce,
            @Column(name = "account_wrapped_key", nullable = false) byte[] wrappedKey,
            @Column(name = "key_id", nullable = false) String keyId) {
    }

    public BankAccountCipher(String keyring, String keyId) {
        this(keyring, keyId, TenantKeys.OFF);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public BankAccountCipher(@Value("${meno.payment.vault.wrapping-keyring:}") String keyring,
            @Value("${meno.payment.vault.key-id:}") String keyId, TenantKeys tenantKeys) {
        this.tenantKeys = tenantKeys;
        this.keyId = keyId == null ? "" : keyId.trim();
        this.keys = parse(keyring);
    }

    public Sealed seal(UUID tenantId, UUID recordId, String number) {
        byte[] wrapping = tenantKeys.key("BANK", keys, tenantKeys.activeId(keyId, tenantId), tenantId, true);
        if (keyId.isEmpty() || wrapping == null) {
            throw notConfigured();
        }
        byte[] dataKey = random(KEY_BYTES);
        byte[] nonce = random(NONCE_BYTES);
        byte[] keyNonce = random(NONCE_BYTES);
        byte[] aad = aad(tenantId, recordId);
        try {
            byte[] ciphertext = crypt(Cipher.ENCRYPT_MODE, dataKey, nonce, aad,
                    number.getBytes(StandardCharsets.UTF_8));
            byte[] wrapped = crypt(Cipher.ENCRYPT_MODE, wrapping, keyNonce, aad, dataKey);
            // The key's own nonce travels in front of the wrapped key.
            ByteArrayOutputStream wrappedKey = new ByteArrayOutputStream();
            wrappedKey.writeBytes(keyNonce);
            wrappedKey.writeBytes(wrapped);
            return new Sealed(ciphertext, nonce, wrappedKey.toByteArray(), tenantKeys.activeId(keyId, tenantId));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Bank account encryption failed", e);
        }
    }

    public String open(UUID tenantId, UUID recordId, Sealed sealed) {
        byte[] wrapping = tenantKeys.key("BANK", keys, sealed.keyId(), tenantId, false);
        if (wrapping == null) {
            throw notConfigured();
        }
        try {
            byte[] aad = aad(tenantId, recordId);
            byte[] dataKey = crypt(Cipher.DECRYPT_MODE, wrapping, Arrays.copyOfRange(sealed.wrappedKey(), 0, NONCE_BYTES),
                    aad, Arrays.copyOfRange(sealed.wrappedKey(), NONCE_BYTES, sealed.wrappedKey().length));
            return new String(crypt(Cipher.DECRYPT_MODE, dataKey, sealed.nonce(), aad, sealed.ciphertext()),
                    StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new MarunthagamException(ErrorKind.UNAVAILABLE, "PAYMENT_VAULT_DECRYPT_FAILED",
                    "Bank accounts are temporarily unavailable. Contact your administrator.");
        }
    }

    public boolean ready() {
        return !keyId.isEmpty() && keys.containsKey(keyId);
    }

    public String activeKeyId() {
        return ready() ? tenantKeys.activeId(keyId, com.setupsworks.marunthagam.security.TenantContext.tenantId().orElse(null)) : "";
    }

    /** The same data key wrapped under the active key (key rotation, PLT-36); the ciphertext stays as it is. */
    public byte[] rewrap(UUID tenantId, UUID recordId, byte[] wrappedKey, String oldKeyId) {
        byte[] old = tenantKeys.key("BANK", keys, oldKeyId, tenantId, false);
        byte[] wrapping = tenantKeys.key("BANK", keys, tenantKeys.activeId(keyId, tenantId), tenantId, true);
        if (old == null || keyId.isEmpty() || wrapping == null) {
            throw notConfigured();
        }
        try {
            byte[] aad = aad(tenantId, recordId);
            byte[] dataKey = crypt(Cipher.DECRYPT_MODE, old, Arrays.copyOfRange(wrappedKey, 0, NONCE_BYTES), aad, Arrays.copyOfRange(wrappedKey, NONCE_BYTES, wrappedKey.length));
            byte[] keyNonce = random(NONCE_BYTES);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.writeBytes(keyNonce);
            out.writeBytes(crypt(Cipher.ENCRYPT_MODE, wrapping, keyNonce, aad, dataKey));
            return out.toByteArray();
        } catch (GeneralSecurityException e) {
            throw new MarunthagamException(ErrorKind.UNAVAILABLE, "PAYMENT_VAULT_DECRYPT_FAILED", "Bank accounts are temporarily unavailable. Contact your administrator.");
        }
    }

    /** A keyed one-way fingerprint, so the same number can be recognised without keeping it. A key change makes a new one. */
    public String fingerprint(UUID tenantId, String text) {
        byte[] key = keys.get(keyId);
        if (keyId.isEmpty() || key == null) {
            throw notConfigured();
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(("bank_fingerprint:" + tenantId + ":" + text).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Bank account fingerprint failed", e);
        }
    }

    private static MarunthagamException notConfigured() {
        return new MarunthagamException(ErrorKind.UNAVAILABLE, "PAYMENT_VAULT_NOT_CONFIGURED",
                "Secure bank account storage isn't set up. Contact your administrator.");
    }

    private byte[] random(int length) {
        byte[] bytes = new byte[length];
        random.nextBytes(bytes);
        return bytes;
    }

    private static byte[] crypt(int mode, byte[] key, byte[] nonce, byte[] aad, byte[] input)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        SecretKey secret = new SecretKeySpec(key, "AES");
        cipher.init(mode, secret, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(aad);
        return cipher.doFinal(input);
    }

    private static byte[] aad(UUID tenantId, UUID recordId) {
        return ("bank_account:" + tenantId + ":" + recordId).getBytes(StandardCharsets.UTF_8);
    }

    /** {@code key-id:base64(32 bytes)} entries separated by ';'. A malformed or wrong-length entry is ignored. */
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
                // not base64: ignored, so the service fails closed instead of using a bad key
            }
        }
        return result;
    }
}
