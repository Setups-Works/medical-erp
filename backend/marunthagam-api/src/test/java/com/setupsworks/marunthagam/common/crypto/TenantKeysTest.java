package com.setupsworks.marunthagam.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** SEC-03: with the layer off, key ids and keys are exactly what they were. */
class TenantKeysTest {

    @Test
    void offChangesNothing() {
        UUID tenant = UUID.randomUUID();
        byte[] master = new byte[32];
        assertThat(TenantKeys.OFF.activeId("k1", tenant)).isEqualTo("k1");
        assertThat(TenantKeys.OFF.key("FIELD", Map.of("k1", master), "k1", tenant, false)).isSameAs(master);
        assertThat(TenantKeys.OFF.key("FIELD", Map.of("k1", master), "tk:k1", tenant, false)).isNull();
    }
}
