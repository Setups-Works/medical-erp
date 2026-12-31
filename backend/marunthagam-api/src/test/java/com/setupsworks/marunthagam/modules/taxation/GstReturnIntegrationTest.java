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

/** GST-03/04/05/10: a new business sees no documents of any other (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=gst-terms"
})
@AutoConfigureMockMvc
class GstReturnIntegrationTest {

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
                values (?, ?, 'UNREGISTERED', 'Sample Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                    '33', now(), now())""", id, who.tenantId()));
        return id;
    }

    @Test
    void returnsArePerBusiness() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "gst", "gst-terms");
        String token = owner.bearer();
        String stranger = CrossTenantSupport.signUp(mvc, "gst-b", "gst-terms").bearer();
        UUID company = company(owner);
        for (String path : new String[] { "gstr3b", "itc", "reconciliation" }) {
            mvc.perform(get("/api/v1/gst/returns/" + path).param("period", "2026-12").header("Authorization", token))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/gst/returns/itc").param("period", "2026-12").header("Authorization", token))
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get("/api/v1/gst/returns/itc").param("period", "2026-12").param("companyId", company.toString())
                .header("Authorization", stranger)).andExpect(status().isNotFound());
    }
}
