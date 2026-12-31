package com.setupsworks.marunthagam.modules.compliance.domain;

import jakarta.persistence.Embeddable;

/** One text sealed by {@link PatientVaultCipher}: only ciphertext is stored, and only the service opens it. */
@Embeddable
public record SealedText(byte[] ciphertext, byte[] nonce, byte[] wrappedKey, String keyId) {

    public static SealedText of(PatientVaultCipher.Sealed sealed) {
        return new SealedText(sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId());
    }

    @Override
    public String toString() {
        return "SealedText";
    }
}
