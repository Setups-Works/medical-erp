package com.setupsworks.marunthagam.modules.notification;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

/** ADM-01: a new business sees no other business's connection (cross-tenant), and a stranger's webhook is refused. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=whatsapp-terms"
})
@AutoConfigureMockMvc
class WhatsAppConnectionIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void connectionIsPerBusiness() throws Exception {
        String token = CrossTenantSupport.signUp(mvc, "waconn", "whatsapp-terms").bearer();
        mvc.perform(get("/api/v1/whatsapp-connection").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.connected").value(false));
        mvc.perform(get("/api/v1/public/whatsapp/" + UUID.randomUUID()).param("hub.verify_token", "guess")
                .param("hub.challenge", "1")).andExpect(status().isForbidden());
    }
}
