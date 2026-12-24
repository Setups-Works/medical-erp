package com.setupsworks.marunthagam.modules.subscription;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** LIC-09: a new business sees no licenses, and nobody reads them without signing in. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=lh-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class LicenseHistoryIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void ownHistoryOnly() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "lha", "lh-terms");
        mvc.perform(get("/api/v1/license/history").header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get("/api/v1/license/history")).andExpect(status().isUnauthorized());
    }
}
