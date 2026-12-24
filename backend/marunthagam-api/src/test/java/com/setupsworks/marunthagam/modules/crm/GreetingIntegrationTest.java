package com.setupsworks.marunthagam.modules.crm;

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

/** CRM-12: a new business sees none of another's dates or festivals (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms"
})
@AutoConfigureMockMvc
class GreetingIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void greetingsArePerBusiness() throws Exception {
        String token = CrossTenantSupport.signUp(mvc, "greet", "crm-terms").bearer();
        mvc.perform(get("/api/v1/crm/greetings").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.occasions.length()").value(0));
    }
}
