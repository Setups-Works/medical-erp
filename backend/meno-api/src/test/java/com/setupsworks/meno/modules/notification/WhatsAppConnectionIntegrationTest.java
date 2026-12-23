package com.setupsworks.meno.modules.notification;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** ADM-01: a new business sees no other business's connection (cross-tenant), and a stranger's webhook is refused. */
class WhatsAppConnectionIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void connectionIsPerBusiness() throws Exception {
        var owner = register("wa." + UUID.randomUUID() + "@example.com", PASSWORD, "ADM-01 Medicals");
        String token = body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
        mvc.perform(get("/api/v1/whatsapp-connection").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.connected").value(false));
        mvc.perform(get("/api/v1/public/whatsapp/" + UUID.randomUUID()).param("hub.verify_token", "guess")
                .param("hub.challenge", "1")).andExpect(status().isForbidden());
    }
}
