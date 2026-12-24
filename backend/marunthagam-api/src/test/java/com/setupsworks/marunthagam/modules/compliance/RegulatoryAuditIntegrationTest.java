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

/** CMP-11: a new business sees none of another's compliance activity (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=compliance-terms"
})
@AutoConfigureMockMvc
class RegulatoryAuditIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void activityIsPerBusiness() throws Exception {
        String token = CrossTenantSupport.signUp(mvc, "regaudit", "compliance-terms").bearer();
        mvc.perform(get("/api/v1/compliance/audit").param("from", "2026-01-01").param("to", "2026-01-31")
                .header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    }
}
