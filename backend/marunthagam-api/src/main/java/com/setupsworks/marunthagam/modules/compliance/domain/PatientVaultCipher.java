package com.setupsworks.marunthagam.modules.compliance.domain;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import com.setupsworks.marunthagam.common.crypto.TenantKeys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Envelope encryption for restricted patient fields and attachments. The KEK comes from Key Vault/app settings. */
@Component
public final class PatientVaultCipher {

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final Map<String, byte[]> wrappingKeys;
    private final String keyId;
    private final SecureRandom random = new SecureRandom();
    private final TenantKeys tenantKeys;

    public record Sealed(byte[] ciphertext, byte[] nonce, byte[] wrappedKey, String keyId) { }

    public PatientVaultCipher(String keyring, String keyId) {
        this(keyring, keyId, TenantKeys.OFF);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PatientVaultCipher(@Value("${meno.compliance.vault.wrapping-keyring:}") String keyring,
            @Value("${meno.compliance.vault.key-id:}") String keyId, TenantKeys tenantKeys) {
        this.tenantKeys = tenantKeys;
        this.keyId = keyId == null ? "" : keyId.trim();
        this.wrappingKeys = parseKeyring(keyring);
    }

    public Sealed seal(UUID tenantId, UUID recordId, byte[] plain) {
        ensureReady();
        try {
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256, random);
            SecretKey dataKey = generator.generateKey();
            byte[] nonce = nonce();
            byte[] aad = aad(tenantId, recordId);
            byte[] encrypted = crypt(Cipher.ENCRYPT_MODE, dataKey, nonce, aad, plain);
            byte[] keyNonce = nonce();
            byte[] wrapped = crypt(Cipher.ENCRYPT_MODE, new SecretKeySpec(activeKey(tenantId), "AES"), keyNonce,
                    aad, dataKey.getEncoded());
            return new Sealed(encrypted, nonce, ByteBuffer.allocate(keyNonce.length + wrapped.length)
                    .put(keyNonce).put(wrapped).array(), tenantKeys.activeId(keyId, tenantId));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Patient vault encryption failed", e);
        }
    }

    public byte[] open(UUID tenantId, UUID recordId, byte[] ciphertext, byte[] nonce, byte[] wrappedKey,
            String storedKeyId) {
        ensureReady();
        byte[] wrappingKey = tenantKeys.key("PATIENT", wrappingKeys, storedKeyId, tenantId, false);
        if (wrappingKey == null || wrappedKey == null || wrappedKey.length <= NONCE_BYTES) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "COMPLIANCE_VAULT_KEY_UNAVAILABLE",
                    "This prescription is temporarily unavailable. Contact your administrator.");
        }
        try {
            byte[] keyNonce = Arrays.copyOfRange(wrappedKey, 0, NONCE_BYTES);
            byte[] encryptedKey = Arrays.copyOfRange(wrappedKey, NONCE_BYTES, wrappedKey.length);
            byte[] aad = aad(tenantId, recordId);
            byte[] rawKey = crypt(Cipher.DECRYPT_MODE, new SecretKeySpec(wrappingKey, "AES"), keyNonce, aad, encryptedKey);
            return crypt(Cipher.DECRYPT_MODE, new SecretKeySpec(rawKey, "AES"), nonce, aad, ciphertext);
        } catch (GeneralSecurityException e) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "COMPLIANCE_VAULT_DECRYPT_FAILED",
                    "This prescription is temporarily unavailable. Contact your administrator.");
        }
    }

    /** The text of a sealed column, null when nothing was kept. */
    public String openText(UUID tenantId, UUID recordId, SealedText sealed) {
        return sealed == null ? null : new String(open(tenantId, recordId, sealed.ciphertext(), sealed.nonce(),
                sealed.wrappedKey(), sealed.keyId()), java.nio.charset.StandardCharsets.UTF_8);
    }

    public boolean ready() {
        return !keyId.isBlank() && activeKeyOrNull() != null;
    }

    public String activeKeyId() {
        return ready() ? tenantKeys.activeId(keyId, com.setupsworks.marunthagam.security.TenantContext.tenantId().orElse(null)) : "";
    }

    /** The same data key wrapped under the active key (key rotation, PLT-36); the ciphertext stays as it is. */
    public byte[] rewrap(UUID tenantId, UUID recordId, byte[] wrappedKey, String oldKeyId) {
        ensureReady();
        byte[] old = tenantKeys.key("PATIENT", wrappingKeys, oldKeyId, tenantId, false);
        if (old == null || wrappedKey == null || wrappedKey.length <= NONCE_BYTES) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "COMPLIANCE_VAULT_KEY_UNAVAILABLE", "This record is temporarily unavailable. Contact your administrator.");
        }
        try {
            byte[] aad = aad(tenantId, recordId);
            byte[] rawKey = crypt(Cipher.DECRYPT_MODE, new SecretKeySpec(old, "AES"), Arrays.copyOfRange(wrappedKey, 0, NONCE_BYTES), aad, Arrays.copyOfRange(wrappedKey, NONCE_BYTES, wrappedKey.length));
            byte[] keyNonce = nonce();
            byte[] wrapped = crypt(Cipher.ENCRYPT_MODE, new SecretKeySpec(activeKey(tenantId), "AES"), keyNonce, aad, rawKey);
            return ByteBuffer.allocate(keyNonce.length + wrapped.length).put(keyNonce).put(wrapped).array();
        } catch (GeneralSecurityException e) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "COMPLIANCE_VAULT_DECRYPT_FAILED", "This record is temporarily unavailable. Contact your administrator.");
        }
    }

    private void ensureReady() {
        if (keyId.isBlank() || activeKeyOrNull() == null) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "COMPLIANCE_VAULT_NOT_CONFIGURED",
                    "Secure prescription storage isn't configured. Contact your administrator.");
        }
    }

    private byte[] activeKey(UUID tenantId) {
        byte[] key = tenantKeys.key("PATIENT", wrappingKeys, tenantKeys.activeId(keyId, tenantId), tenantId, true);
        if (key == null) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "COMPLIANCE_VAULT_NOT_CONFIGURED",
                    "Secure prescription storage isn't configured. Contact your administrator.");
        }
        return key;
    }

    private byte[] activeKeyOrNull() { return wrappingKeys.get(keyId); }

    private static Map<String, byte[]> parseKeyring(String value) {
        Map<String, byte[]> result = new LinkedHashMap<>();
        if (value == null || value.isBlank()) return Map.of();
        for (String pair : value.split(";")) {
            int separator = pair.indexOf(':');
            if (separator <= 0) continue;
            byte[] key = decodeKey(pair.substring(separator + 1));
            if (key != null) result.put(pair.substring(0, separator).trim(), key);
        }
        return Map.copyOf(result);
    }

    private static byte[] decodeKey(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            byte[] bytes = Base64.getDecoder().decode(value.trim());
            return bytes.length == 32 ? bytes : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private byte[] nonce() {
        byte[] bytes = new byte[NONCE_BYTES];
        random.nextBytes(bytes);
        return bytes;
    }

    private static byte[] aad(UUID tenantId, UUID recordId) {
        return ("meno:patient-vault:" + tenantId + ":" + recordId)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static byte[] crypt(int mode, SecretKey key, byte[] nonce, byte[] aad, byte[] value)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(aad);
        return cipher.doFinal(value);
    }
}
