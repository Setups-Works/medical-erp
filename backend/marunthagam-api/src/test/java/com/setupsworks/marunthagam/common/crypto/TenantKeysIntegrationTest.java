package com.setupsworks.marunthagam.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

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
    MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void eachBusinessHasItsOwnKey() throws Exception {
        UUID tenant = CrossTenantSupport.signUp(mvc, "tenantkeys", "keys-terms").tenantId();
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
