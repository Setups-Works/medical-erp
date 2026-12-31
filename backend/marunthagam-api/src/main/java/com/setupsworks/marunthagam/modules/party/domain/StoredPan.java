package com.setupsworks.marunthagam.modules.party.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** A {@link Party}'s PAN as it is kept: sealed (PLT-36), or as plain text while no key is set. Never both. */
@Embeddable
public record StoredPan(@Column(name = "pan") String plain, @Column(name = "pan_ciphertext") byte[] ciphertext,
        @Column(name = "pan_nonce") byte[] nonce, @Column(name = "pan_wrapped_key") byte[] wrappedKey,
        @Column(name = "pan_key_id") String keyId,
        @JdbcTypeCode(SqlTypes.CHAR) @Column(name = "pan_last4", length = 4) String last4) {

    public static StoredPan plain(String pan) {
        return new StoredPan(pan, null, null, null, null, null);
    }
}
