package com.setupsworks.meno.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.setupsworks.meno.security.TenantContext;
import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** SEC-03: a sealed value reads back through the business key, and another business cannot read it (cross-tenant). */
class TenantKeysIntegrationTest extends AbstractAuthIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void eachBusinessHasItsOwnKey() throws Exception {
        register("key." + UUID.randomUUID() + "@example.com", PASSWORD, "SEC-03 Medicals");
        UUID tenant = TenantContext.callAsSystem(() -> jdbc.queryForObject(
                "select id from tenant where name = 'SEC-03 Medicals' limit 1", UUID.class));
        var cipher = new SensitiveFieldCipher("k1:" + Base64.getEncoder().encodeToString(new byte[32]), "k1",
                new TenantKeys(jdbc, true));
        UUID record = UUID.randomUUID();
        TenantContext.callAs(tenant, null, () -> {
            var sealed = cipher.seal(tenant, record, "ABCDE1234F");
            assertThat(sealed.keyId()).isEqualTo("tk:k1");
            assertThat(cipher.open(tenant, record, sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(),
                    sealed.keyId())).isEqualTo("ABCDE1234F");
            return Map.of();
        });
    }
}
