package com.setupsworks.meno.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** CRM-06: follow-ups belong to one business (cross-tenant). */
class FollowUpIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void followUpsBelongToOneBusiness() throws Exception {
        String a = bearer();
        String b = bearer();
        mvc.perform(post("/api/v1/crm/follow-ups").header("Authorization", "Bearer " + a)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"id":"%s","title":"Call about payment","dueDate":"2027-01-05"}""".formatted(UUID.randomUUID())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get("/api/v1/crm/follow-ups").header("Authorization", "Bearer " + b))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }

    private String bearer() throws Exception {
        var owner = register("crm." + UUID.randomUUID() + "@example.com", PASSWORD, "CRM-06 Medicals");
        return body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
    }
}
