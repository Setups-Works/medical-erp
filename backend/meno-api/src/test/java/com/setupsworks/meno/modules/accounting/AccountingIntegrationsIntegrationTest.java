package com.setupsworks.meno.modules.accounting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** INT-15: a new business sees no other business's Zoho connection (cross-tenant). */
class AccountingIntegrationsIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void zohoIsPerBusiness() throws Exception {
        var owner = register("acc." + UUID.randomUUID() + "@example.com", PASSWORD, "INT-15 Medicals");
        String token = body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
        mvc.perform(get("/api/v1/accounting/integrations/zoho").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.connected").value(false));
    }
}
