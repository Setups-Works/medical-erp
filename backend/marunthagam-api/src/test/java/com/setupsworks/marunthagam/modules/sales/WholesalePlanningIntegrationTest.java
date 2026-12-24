package com.setupsworks.marunthagam.modules.sales;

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

@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=2026-10-01" })
@AutoConfigureMockMvc
class WholesalePlanningIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void aNewBusinessSeesNoOtherBusinessesData() throws Exception {
        String other = CrossTenantSupport.signUp(mvc, "planning-b", "2026-10-01").bearer();
        mvc.perform(get("/api/v1/wholesale-planning/routes").header("Authorization", other)).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/v1/wholesale-planning/trips").header("Authorization", other)).andExpect(status().isOk()).andExpect(jsonPath("$.trips").isEmpty());
        mvc.perform(get("/api/v1/wholesale-planning/scheme-claims?from=2026-04-01&to=2026-04-30").header("Authorization", other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.claims").isEmpty());
    }
}
