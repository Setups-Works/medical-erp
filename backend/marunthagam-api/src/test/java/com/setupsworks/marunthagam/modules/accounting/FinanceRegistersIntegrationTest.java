package com.setupsworks.marunthagam.modules.accounting;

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

import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.setupsworks.marunthagam.support.CrossTenantSupport;

@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=2026-10-01" })
@AutoConfigureMockMvc
class FinanceRegistersIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void eachBusinessSeesOnlyItsOwnRegisters() throws Exception {
        String other = CrossTenantSupport.signUp(mvc, "registers-b", "2026-10-01").bearer();
        for (String path : new String[] { "/api/v1/accounting/tax-sections", "/api/v1/accounting/tax-deductions", "/api/v1/accounting/assets", "/api/v1/accounting/loans" }) {
            mvc.perform(get(path).header("Authorization", other)).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        }
        mvc.perform(get("/api/v1/reports/cash-forecast").header("Authorization", other)).andExpect(status().isOk());
    }
}
