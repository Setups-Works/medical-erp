package com.setupsworks.marunthagam.common.crypto;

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
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Envelope encryption for sensitive text fields that have no vault of their own (the PAN of a customer or supplier, PLT-36): a new AES-256 data key per value, wrapped by the configured key, both bound to the business and the
 * record (AES-GCM associated data). Keyring {@code meno.security.vault.wrapping-keyring} ({@code key-id:base64(32 bytes)} entries separated by ';'), active key {@code meno.security.vault.key-id}. Older key ids stay
 * readable until every row is re-wrapped. Separate keys from the bank and patient vaults. When no key is configured {@link #ready()} is false: callers keep working and the security policies page says the field is not encrypted.
 */
@Component
public final class SensitiveFieldCipher {

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final Map<String, byte[]> keys;
    private final String keyId;
    private final SecureRandom random = new SecureRandom();
    private final TenantKeys tenantKeys;

    public record Sealed(byte[] ciphertext, byte[] nonce, byte[] wrappedKey, String keyId) {
    }

    public SensitiveFieldCipher(String keyring, String keyId) {
        this(keyring, keyId, TenantKeys.OFF);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SensitiveFieldCipher(@Value("${meno.security.vault.wrapping-keyring:}") String keyring, @Value("${meno.security.vault.key-id:}") String keyId, TenantKeys tenantKeys) {
        this.tenantKeys = tenantKeys;
        this.keyId = keyId == null ? "" : keyId.trim();
        this.keys = parse(keyring);
    }

    public boolean ready() {
        return !keyId.isEmpty() && keys.containsKey(keyId);
    }

    public String activeKeyId() {
        return ready() ? tenantKeys.activeId(keyId, com.setupsworks.marunthagam.security.TenantContext.tenantId().orElse(null)) : "";
    }

    public Sealed seal(UUID tenantId, UUID recordId, String text) {
        byte[] wrapping = active(tenantId);
        byte[] dataKey = bytes(32);
        byte[] nonce = bytes(NONCE_BYTES);
        byte[] aad = aad(tenantId, recordId);
        try {
            return new Sealed(crypt(Cipher.ENCRYPT_MODE, dataKey, nonce, aad, text.getBytes(StandardCharsets.UTF_8)), nonce, wrap(wrapping, aad, dataKey), tenantKeys.activeId(keyId, tenantId));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Field encryption failed", e);
        }
    }

    public String open(UUID tenantId, UUID recordId, byte[] ciphertext, byte[] nonce, byte[] wrappedKey, String sealedKeyId) {
        byte[] wrapping = tenantKeys.key("FIELD", keys, sealedKeyId, tenantId, false);
        if (wrapping == null) {
            throw unavailable();
        }
        try {
            byte[] aad = aad(tenantId, recordId);
            byte[] dataKey = unwrap(wrapping, aad, wrappedKey);
            return new String(crypt(Cipher.DECRYPT_MODE, dataKey, nonce, aad, ciphertext), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw unavailable();
        }
    }

    /** The same data key wrapped under the active key; the ciphertext stays as it is. */
    public byte[] rewrap(UUID tenantId, UUID recordId, byte[] wrappedKey, String oldKeyId) {
        byte[] old = tenantKeys.key("FIELD", keys, oldKeyId, tenantId, false);
        if (old == null) {
            throw unavailable();
        }
        try {
            byte[] aad = aad(tenantId, recordId);
            return wrap(active(tenantId), aad, unwrap(old, aad, wrappedKey));
        } catch (GeneralSecurityException e) {
            throw unavailable();
        }
    }

    private byte[] wrap(byte[] wrapping, byte[] aad, byte[] dataKey) throws GeneralSecurityException {
        byte[] keyNonce = bytes(NONCE_BYTES);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(keyNonce);
        out.writeBytes(crypt(Cipher.ENCRYPT_MODE, wrapping, keyNonce, aad, dataKey));
        return out.toByteArray();
    }

    private static byte[] unwrap(byte[] wrapping, byte[] aad, byte[] wrapped) throws GeneralSecurityException {
        return crypt(Cipher.DECRYPT_MODE, wrapping, Arrays.copyOfRange(wrapped, 0, NONCE_BYTES), aad, Arrays.copyOfRange(wrapped, NONCE_BYTES, wrapped.length));
    }

    private byte[] active(UUID tenantId) {
        if (!ready()) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "SECURITY_VAULT_NOT_CONFIGURED", "Secure field storage isn't set up. Contact your administrator.");
        }
        byte[] key = tenantKeys.key("FIELD", keys, tenantKeys.activeId(keyId, tenantId), tenantId, true);
        if (key == null) {
            throw unavailable();
        }
        return key;
    }

    private static MarunthagamException unavailable() {
        return new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "SECURITY_VAULT_UNAVAILABLE", "A protected field is temporarily unavailable. Contact your administrator.");
    }

    private byte[] bytes(int n) {
        byte[] b = new byte[n];
        random.nextBytes(b);
        return b;
    }

    private static byte[] crypt(int mode, byte[] key, byte[] nonce, byte[] aad, byte[] input) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(aad);
        return cipher.doFinal(input);
    }

    private static byte[] aad(UUID tenantId, UUID recordId) {
        return ("meno:sensitive-field:" + tenantId + ":" + recordId).getBytes(StandardCharsets.UTF_8);
    }

    private static Map<String, byte[]> parse(String keyring) {
        Map<String, byte[]> result = new LinkedHashMap<>();
        if (keyring == null || keyring.isBlank()) {
            return result;
        }
        for (String pair : keyring.split(";")) {
            int at = pair.indexOf(':');
            if (at <= 0) {
                continue;
            }
            try {
                byte[] key = Base64.getDecoder().decode(pair.substring(at + 1).trim());
                if (key.length == 32) {
                    result.put(pair.substring(0, at).trim(), key);
                }
            } catch (IllegalArgumentException ignored) {
                // A malformed entry is ignored.
            }
        }
        return result;
    }
}
