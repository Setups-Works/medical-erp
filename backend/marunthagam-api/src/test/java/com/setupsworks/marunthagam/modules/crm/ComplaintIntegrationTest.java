package com.setupsworks.marunthagam.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** CRM-02: complaints belong to one business (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ComplaintIntegrationTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void complaintsBelongToOneBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "complaint1", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "complaint2", "items-terms");
        mvc.perform(post("/api/v1/crm/complaints").header("Authorization", a.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"id":"%s","typeCode":"DAMAGED","complainant":"Ravi","details":"Broken strip","status":"OPEN",
                         "version":-1}""".formatted(UUID.randomUUID())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].number").value(1));
        mvc.perform(get("/api/v1/crm/complaints").header("Authorization", b.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }
}
