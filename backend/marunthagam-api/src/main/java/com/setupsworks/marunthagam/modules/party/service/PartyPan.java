package com.setupsworks.marunthagam.modules.party.service;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.StoredPan;

import org.springframework.stereotype.Component;

/** Seals and opens a party's PAN (PLT-36). Without a key it is kept as plain text and the security page says so. */
@Component
class PartyPan {

    private final SensitiveFieldCipher cipher;

    PartyPan(SensitiveFieldCipher cipher) {
        this.cipher = cipher;
    }

    /** Null when the party has none. */
    String open(Party party) {
        StoredPan p = party.getPan();
        if (p == null) {
            return null;
        }
        return p.ciphertext() == null ? p.plain()
                : cipher.open(party.getTenantId(), party.getId(), p.ciphertext(), p.nonce(), p.wrappedKey(), p.keyId());
    }

    /** Null for no PAN. */
    StoredPan store(Party party, String pan) {
        if (pan == null) {
            return null;
        }
        if (!cipher.ready()) {
            return StoredPan.plain(pan);
        }
        var sealed = cipher.seal(party.getTenantId(), party.getId(), pan);
        return new StoredPan(null, sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId(),
                pan.substring(pan.length() - 4));
    }
}
