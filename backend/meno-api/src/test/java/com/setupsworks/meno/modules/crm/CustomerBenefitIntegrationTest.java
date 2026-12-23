package com.setupsworks.meno.modules.crm;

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

import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.TestcontainersConfiguration;

/** PTY-08 / CRM-08: an unknown (or another business's) customer has no benefits (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms"
})
@AutoConfigureMockMvc
class CustomerBenefitIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void nothingForACustomerOfAnotherBusiness() throws Exception {
        String token = CrossTenantSupport.signUp(mvc, "bnft", "crm-terms").bearer();
        mvc.perform(get("/api/v1/crm/customers/{id}/benefits", UUID.randomUUID())
                        .header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.points").value(0));
    }
}
