package com.setupsworks.meno.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** PTY-09: a new business sees none of another's refills (cross-tenant). */
class RefillIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void refillsArePerBusiness() throws Exception {
        var owner = register("crm." + UUID.randomUUID() + "@example.com", PASSWORD, "PTY-09 Medicals");
        String token = body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
        mvc.perform(get("/api/v1/crm/refills").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }
}
