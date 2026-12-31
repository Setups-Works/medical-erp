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

/** CRM-04: points belong to one business; another one sees none and cannot add any (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms",
        "meno.rate-limit.enabled=false"
})
@AutoConfigureMockMvc
class LoyaltyLedgerIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void ledgerIsPerBusiness() throws Exception {
        SignedUp a = signUp("crmla");
        SignedUp b = signUp("crmlb");
        UUID customer = customer(a);
        String entry = """
                {"id":"%s","partyId":"%s","type":"ADJUST","points":40,"note":"Opening points"}"""
                .formatted(UUID.randomUUID(), customer);

        as(a, post("/api/v1/crm/loyalty-entries").content(entry)).andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(40));
        // The same entry again changes nothing.
        as(a, post("/api/v1/crm/loyalty-entries").content(entry)).andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(40)).andExpect(jsonPath("$.items.length()").value(1));

        as(b, get("/api/v1/crm/loyalty-entries").param("partyId", customer.toString())).andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(0)).andExpect(jsonPath("$.items.length()").value(0));
        as(b, get("/api/v1/crm/loyalty-entries")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        as(b, post("/api/v1/crm/loyalty-entries").content("""
                {"id":"%s","partyId":"%s","type":"ADJUST","points":5,"note":"Not my customer"}"""
                .formatted(UUID.randomUUID(), customer))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CRM_CUSTOMER_NOT_FOUND"));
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
