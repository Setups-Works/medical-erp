package com.setupsworks.marunthagam.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.http.MediaType;

import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

/** CRM-06: follow-ups belong to one business (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms"
})
@AutoConfigureMockMvc
class FollowUpIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void followUpsBelongToOneBusiness() throws Exception {
        String a = CrossTenantSupport.signUp(mvc, "flwpa", "crm-terms").bearer();
        String b = CrossTenantSupport.signUp(mvc, "flwpb", "crm-terms").bearer();
        mvc.perform(post("/api/v1/crm/follow-ups").header("Authorization", a)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"id":"%s","title":"Call about payment","dueDate":"2027-01-05"}""".formatted(UUID.randomUUID())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get("/api/v1/crm/follow-ups").header("Authorization", b))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }
}
