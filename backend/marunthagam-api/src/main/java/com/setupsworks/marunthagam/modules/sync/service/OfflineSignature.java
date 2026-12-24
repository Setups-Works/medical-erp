package com.setupsworks.marunthagam.modules.sync.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

import com.setupsworks.marunthagam.modules.sync.api.OfflineBills.Envelope;

/** The signed form of an offline bill and its Ed25519 verification (contracts/sync/offline-bill-signature.md). */
final class OfflineSignature {

    private OfflineSignature() {
    }

    static String message(Envelope e) {
        return String.join("\n", "meno-offline-bill/v1", e.deviceId().toString(), e.key().toString(),
                e.issuedAt().toString(), e.payload());
    }

    /** @return the key when the text is a base64 X.509 Ed25519 public key, else null */
    static PublicKey publicKey(String base64) {
        try {
            return KeyFactory.getInstance("Ed25519")
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return null;
        }
    }

    static boolean verify(String publicKey, Envelope e) {
        PublicKey key = publicKey == null ? null : publicKey(publicKey);
        if (key == null) {
            return false;
        }
        try {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(key);
            verifier.update(message(e).getBytes(StandardCharsets.UTF_8));
            return verifier.verify(Base64.getDecoder().decode(e.signature()));
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            return false;
        }
    }
}
