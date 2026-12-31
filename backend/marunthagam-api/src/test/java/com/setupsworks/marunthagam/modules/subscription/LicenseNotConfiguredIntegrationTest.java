package com.setupsworks.marunthagam.modules.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Without a hashing pepper nothing can be activated (503), and the attempt is still recorded. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=lic-nc-terms",
        "meno.rate-limit.enabled=false",
        "meno.subscription.license.key-pepper="
})
@AutoConfigureMockMvc
class LicenseNotConfiguredIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void activationFailsClosedWithoutAPepper() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "licnc", "lic-nc-terms");
        mvc.perform(post("/api/v1/license/activate").header("Authorization", owner.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"licenseKey\":\"MENO-5NS3J-RB2M2-4QZRH-F7SW3\"}")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_LICENSE_NOT_CONFIGURED"));
        assertThat(TenantContext.callAsSystem(() -> jdbc.queryForList(
                "select outcome from license_activation_attempt where tenant_id = ?", String.class, owner.tenantId())))
                .containsExactly("NOT_CONFIGURED");
    }
}
