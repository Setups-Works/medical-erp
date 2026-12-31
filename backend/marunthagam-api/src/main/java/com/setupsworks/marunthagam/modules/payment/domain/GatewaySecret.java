package com.setupsworks.marunthagam.modules.payment.domain;

import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** A payment provider secret, sealed for the row it is on. Never returned, logged or audited. */
@Embeddable
public record GatewaySecret(@Column(name = "secret_ciphertext", nullable = false) byte[] ciphertext,
        @Column(name = "secret_nonce", nullable = false) byte[] nonce,
        @Column(name = "wrapped_data_key", nullable = false) byte[] wrappedKey,
        @Column(name = "wrapping_key_id", nullable = false) String keyId) {

    static GatewaySecret seal(SensitiveFieldCipher cipher, UUID tenantId, UUID recordId, String secret) {
        SensitiveFieldCipher.Sealed sealed = cipher.seal(tenantId, recordId, secret);
        return new GatewaySecret(sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId());
    }

    String open(SensitiveFieldCipher cipher, UUID tenantId, UUID recordId) {
        return cipher.open(tenantId, recordId, ciphertext, nonce, wrappedKey, keyId);
    }
}
