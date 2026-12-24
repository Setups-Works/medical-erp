package com.setupsworks.marunthagam.modules.compliance;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

/** CMP-10 and ADM-01: a new business sees no other business's stock or keys (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=controlled-terms"
})
@AutoConfigureMockMvc
class ControlledStockIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void recordsArePerBusiness() throws Exception {
        String token = CrossTenantSupport.signUp(mvc, "controlled", "controlled-terms").bearer();
        mvc.perform(get("/api/v1/compliance/controlled-stock").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get("/api/v1/payment-gateway").header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(false));
    }
}
