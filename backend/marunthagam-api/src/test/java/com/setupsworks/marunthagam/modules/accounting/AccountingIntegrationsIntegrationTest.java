package com.setupsworks.marunthagam.modules.accounting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

/** INT-15: a new business sees no other business's Zoho connection (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=accounting-terms"
})
@AutoConfigureMockMvc
class AccountingIntegrationsIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void zohoIsPerBusiness() throws Exception {
        String token = CrossTenantSupport.signUp(mvc, "zoho", "accounting-terms").bearer();
        mvc.perform(get("/api/v1/accounting/integrations/zoho").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.connected").value(false));
    }
}
