package com.setupsworks.marunthagam.modules.compliance.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class PatientVaultCipherTest {

    private static final String KEK = Base64.getEncoder().encodeToString(new byte[32]);
    private static final UUID TENANT = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID RECORD = UUID.fromString("00000000-0000-7000-8000-000000000002");

    @Test
    void envelopeCipherRoundTripsAndBindsCiphertextToTenantAndRecord() {
        PatientVaultCipher cipher = new PatientVaultCipher("k1:" + KEK, "k1");
        byte[] clear = "Synthetic patient name".getBytes(StandardCharsets.UTF_8);

        PatientVaultCipher.Sealed sealed = cipher.seal(TENANT, RECORD, clear);

        assertThat(Arrays.equals(sealed.ciphertext(), clear)).isFalse();
        assertThat(cipher.open(TENANT, RECORD, sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId()))
                .isEqualTo(clear);
        assertThatThrownBy(() -> cipher.open(UUID.randomUUID(), RECORD, sealed.ciphertext(), sealed.nonce(),
                sealed.wrappedKey(), sealed.keyId())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> cipher.open(TENANT, UUID.randomUUID(), sealed.ciphertext(), sealed.nonce(),
                sealed.wrappedKey(), sealed.keyId())).isInstanceOf(RuntimeException.class);
    }

    @Test
    void retainsOldWrappingKeysDuringKeyRotation() {
        PatientVaultCipher writer = new PatientVaultCipher("old:" + KEK, "old");
        PatientVaultCipher.Sealed sealed = writer.seal(TENANT, RECORD, new byte[] {1, 2, 3});
        PatientVaultCipher rotated = new PatientVaultCipher("old:" + KEK + ";new:" + KEK, "new");

        assertThat(rotated.open(TENANT, RECORD, sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId()))
                .containsExactly(1, 2, 3);
    }

    @Test
    void refusesInvalidOrMissingWrappingKeys() {
        PatientVaultCipher cipher = new PatientVaultCipher("invalid", "k1");

        assertThatThrownBy(() -> cipher.seal(TENANT, RECORD, new byte[] {1}))
                .hasMessageContaining("Secure prescription storage isn't configured");
    }
}
