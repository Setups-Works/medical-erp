package com.setupsworks.marunthagam.modules.tenancy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/** ADM-14: the checks report the own tenant's problems only. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=dh-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class DataHealthIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void reportsOnlyTheOwnTenantsProblems() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "dha", "dh-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "dhb", "dh-terms");
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at)
                values (?, ?, 'No Code Tablet', true, now(), now())""", Uuids.v7(), a.tenantId()));
        String hsn = "$.checks[?(@.code=='ITEM_WITHOUT_HSN')].total";
        mvc.perform(get("/api/v1/data-health").header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.checks.length()").value(5)).andExpect(jsonPath(hsn).value(1));
        mvc.perform(get("/api/v1/data-health").header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath(hsn).value(0));
        mvc.perform(get("/api/v1/data-health")).andExpect(status().isUnauthorized());
    }
}
