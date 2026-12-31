package com.setupsworks.marunthagam.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** CRM-03: the figures count one business's customers only (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms",
        "meno.rate-limit.enabled=false"
})
@AutoConfigureMockMvc
class CrmDashboardIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void figuresArePerBusiness() throws Exception {
        SignedUp a = signUp("crmda");
        SignedUp b = signUp("crmdb");
        UUID plan = UUID.randomUUID();
        as(a, post("/api/v1/crm/memberships/plans").content("""
                {"id":"%s","name":"Gold","fee":500,"validityDays":3650,"discountPercent":5,"freeDelivery":true,
                 "active":true,"version":-1}""".formatted(plan))).andExpect(status().isOk());
        as(a, post("/api/v1/crm/memberships").content("""
                {"id":"%s","partyId":"%s","planId":"%s","startsOn":"2026-01-01"}"""
                .formatted(UUID.randomUUID(), customer(a), plan))).andExpect(status().isOk());

        as(a, get("/api/v1/crm/dashboard")).andExpect(status().isOk()).andExpect(jsonPath("$.members").value(1));
        as(b, get("/api/v1/crm/dashboard")).andExpect(status().isOk()).andExpect(jsonPath("$.members").value(0))
                .andExpect(jsonPath("$.activeCustomers").value(0));
    }

    private SignedUp signUp(String label) throws Exception {
        return CrossTenantSupport.signUp(mvc, label, "crm-terms");
    }

    private UUID customer(SignedUp who) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'CUSTOMER', 'Test Customer', true, now(), now())""", id, who.tenantId()));
        return id;
    }

    private ResultActions as(SignedUp who, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON));
    }
}
