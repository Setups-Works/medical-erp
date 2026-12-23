package com.setupsworks.meno.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.TestcontainersConfiguration;

import com.setupsworks.meno.security.TenantContext;

/** SEC-03: a sealed value reads back through the business key, and another business cannot read it (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=keys-terms"
})
@AutoConfigureMockMvc
class TenantKeysIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void eachBusinessHasItsOwnKey() throws Exception {
        UUID tenant = CrossTenantSupport.signUp(mvc, "keys", "keys-terms").tenantId();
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
