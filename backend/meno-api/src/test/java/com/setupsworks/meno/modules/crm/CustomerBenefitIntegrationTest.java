package com.setupsworks.meno.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** PTY-08 / CRM-08: an unknown (or another business's) customer has no benefits (cross-tenant). */
class CustomerBenefitIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void nothingForACustomerOfAnotherBusiness() throws Exception {
        var owner = register("crm." + UUID.randomUUID() + "@example.com", PASSWORD, "PTY-08 Benefits");
        String token = body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
        mvc.perform(get("/api/v1/crm/customers/{id}/benefits", UUID.randomUUID())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.points").value(0));
    }
}
