package com.setupsworks.meno.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** CRM-10: one business cannot read another's segment (cross-tenant). */
class SegmentIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void segmentsBelongToOneBusiness() throws Exception {
        String a = bearer();
        String b = bearer();
        UUID id = UUID.randomUUID();
        mvc.perform(post("/api/v1/crm/segments").header("Authorization", "Bearer " + a)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"id":"%s","name":"Regulars","withinDays":90,"minBills":1,"active":true,"version":-1}"""
                        .formatted(id)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/crm/segments/{id}/members", id).header("Authorization", "Bearer " + a))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/crm/segments/{id}/members", id).header("Authorization", "Bearer " + b))
                .andExpect(status().isNotFound());
    }

    private String bearer() throws Exception {
        var owner = register("crm." + UUID.randomUUID() + "@example.com", PASSWORD, "CRM-10 Medicals");
        return body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
    }
}
