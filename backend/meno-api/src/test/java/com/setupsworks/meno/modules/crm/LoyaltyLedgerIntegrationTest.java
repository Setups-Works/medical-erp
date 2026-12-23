package com.setupsworks.meno.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** CRM-04: another business's customer has no points to see (cross-tenant). */
class LoyaltyLedgerIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void ledgerIsPerBusiness() throws Exception {
        mvc.perform(get("/api/v1/crm/loyalty-entries").param("partyId", UUID.randomUUID().toString())
                        .header("Authorization", "Bearer " + bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    private String bearer() throws Exception {
        var owner = register("crm." + UUID.randomUUID() + "@example.com", PASSWORD, "CRM-04 Medicals");
        return body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
    }
}
