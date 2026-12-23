package com.setupsworks.meno.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** CRM-12: a new business sees none of another's dates or festivals (cross-tenant). */
class GreetingIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void greetingsArePerBusiness() throws Exception {
        var owner = register("crm." + UUID.randomUUID() + "@example.com", PASSWORD, "CRM-12 Medicals");
        String token = body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
        mvc.perform(get("/api/v1/crm/greetings").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.occasions.length()").value(0));
    }
}
