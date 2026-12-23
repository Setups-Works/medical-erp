package com.setupsworks.meno.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** CRM-02: complaints belong to one business (cross-tenant). */
class ComplaintIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void complaintsBelongToOneBusiness() throws Exception {
        String a = bearer();
        String b = bearer();
        mvc.perform(post("/api/v1/crm/complaints").header("Authorization", "Bearer " + a)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"id":"%s","typeCode":"DAMAGED","complainant":"Ravi","details":"Broken strip","status":"OPEN",
                         "version":-1}""".formatted(UUID.randomUUID())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].number").value(1));
        mvc.perform(get("/api/v1/crm/complaints").header("Authorization", "Bearer " + b))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }

    private String bearer() throws Exception {
        var owner = register("crm." + UUID.randomUUID() + "@example.com", PASSWORD, "CRM-02 Medicals");
        return body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
    }
}
