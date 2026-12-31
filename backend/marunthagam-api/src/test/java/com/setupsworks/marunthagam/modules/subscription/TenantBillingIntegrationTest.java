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

/** ADM-10: a business sees only its own bills. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=tb-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class TenantBillingIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void aNewBusinessHasNoBillsAndAnonymousIsRefused() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "tba", "tb-terms");
        mvc.perform(get("/api/v1/subscription/invoices").header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get("/api/v1/subscription/invoices")).andExpect(status().isUnauthorized());
    }
}
