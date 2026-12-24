package com.setupsworks.marunthagam.modules.reporting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The four analytics reports answer for the caller's own business only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=an-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class AnalyticsReportIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void ownBusinessOnly() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ana", "an-terms");
        for (String report : new String[] { "gst", "cash-flow", "commissions", "retention" }) {
            String url = "/api/v1/reports/" + report;
            mvc.perform(get(url).header("Authorization", a.bearer())).andExpect(status().isOk())
                    .andExpect(jsonPath("$.columns").isArray());
            mvc.perform(get(url).header("Authorization", a.bearer()).param("branchId", UUID.randomUUID().toString()))
                    .andExpect(status().isBadRequest());
            mvc.perform(get(url)).andExpect(status().isUnauthorized());
        }
    }
}
