package com.setupsworks.meno.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** ENG-01: a new business sees none of another's campaigns (cross-tenant). */
class CampaignIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void campaignsArePerBusiness() throws Exception {
        var owner = register("crm." + UUID.randomUUID() + "@example.com", PASSWORD, "ENG-01 Medicals");
        String token = body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
        mvc.perform(get("/api/v1/crm/campaigns").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }
}
