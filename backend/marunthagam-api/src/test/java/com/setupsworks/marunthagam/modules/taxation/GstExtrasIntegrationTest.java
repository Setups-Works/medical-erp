package com.setupsworks.marunthagam.modules.taxation;

import org.springframework.jdbc.core.JdbcTemplate;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import java.util.UUID;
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

/** GST-12/13/14 and CMP-02: a new business sees no other business's records (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=extras-terms"
})
@AutoConfigureMockMvc
class GstExtrasIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    /** A company as onboarding would create it; returns its id. */
    private UUID company(SignedUp who) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                    state_code, created_at, updated_at)
                values (?, ?, 'REGULAR', 'Sample Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                    '33', now(), now())""", id, who.tenantId()));
        return id;
    }

    @Test
    void recordsArePerBusiness() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "extras", "extras-terms");
        String token = owner.bearer();
        String stranger = CrossTenantSupport.signUp(mvc, "extras-b", "extras-terms").bearer();
        UUID company = company(owner);
        for (String path : new String[] { "/api/v1/gst/rcm?period=2026-12", "/api/v1/gst/ims?period=2026-12" }) {
            mvc.perform(get(path).header("Authorization", token)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(0));
        }
        mvc.perform(get("/api/v1/gst/gstr9?year=2026-27").header("Authorization", token)).andExpect(status().isOk());
        // GST-07: CMP-08 / GSTR-4 figures, and another business can't name this company.
        String mine = com.jayway.jsonpath.JsonPath.read(mvc.perform(get("/api/v1/gst/composition?year=2026-27").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.quarters.length()").value(4))
                .andExpect(jsonPath("$.quarters[0].due").value("2026-07-18"))
                // Notification 05/2026: goods and services rows from October 2026.
                .andExpect(jsonPath("$.quarters[1].rows.length()").value(3))
                .andExpect(jsonPath("$.quarters[2].rows.length()").value(5))
                .andExpect(jsonPath("$.annualDue").value("2027-06-30")).andReturn().getResponse().getContentAsString(), "$.companyId");
        mvc.perform(get("/api/v1/gst/composition?year=2026-27&companyId=" + mine).header("Authorization", stranger))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/compliance/schedule-x").header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.copies.length()").value(0));
        mvc.perform(get("/api/v1/gst/rcm").param("period", "2026-12").param("companyId", company.toString())
                .header("Authorization", stranger)).andExpect(status().isNotFound());
    }
}
