package com.setupsworks.meno.modules.compliance;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** CMP-11: a new business sees none of another's compliance activity (cross-tenant). */
class RegulatoryAuditIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void activityIsPerBusiness() throws Exception {
        var owner = register("cmp." + UUID.randomUUID() + "@example.com", PASSWORD, "CMP-11 Medicals");
        String token = body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
        mvc.perform(get("/api/v1/compliance/audit").param("from", "2026-01-01").param("to", "2026-01-31")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }
}
