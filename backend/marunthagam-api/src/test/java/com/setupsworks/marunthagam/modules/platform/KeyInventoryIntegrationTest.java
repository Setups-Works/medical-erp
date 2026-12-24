package com.setupsworks.marunthagam.modules.platform;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

/** SEC-03: a business user can never read the key inventory. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=kv-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class KeyInventoryIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void staffOnly() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "kva", "kv-terms");
        mvc.perform(get("/api/v1/platform/keys")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/platform/keys").header("Authorization", a.bearer()))
                .andExpect(status().is4xxClientError());
    }
}
