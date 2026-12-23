package com.setupsworks.meno.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** CRM-03: a new business sees only its own (empty) figures (cross-tenant). */
class CrmDashboardIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void figuresArePerBusiness() throws Exception {
        var owner = register("crm." + UUID.randomUUID() + "@example.com", PASSWORD, "CRM-03 Medicals");
        String token = body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
        mvc.perform(get("/api/v1/crm/dashboard").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activeCustomers").value(0));
    }
}
