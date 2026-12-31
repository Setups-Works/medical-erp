package com.setupsworks.marunthagam.modules.party;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The warning when a customer is chosen for a sale (PTY-15): a GSTIN the portal last showed as cancelled or suspended
 * flags the sale, an active or never-checked one says nothing; another business's customer and a supplier are 404.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CustomerSaleCheckIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailSender emailSender;

    @Test
    void aCancelledOrSuspendedGstinWarnsAtSaleAndNothingElseDoes() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "salea", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "saleb", "items-terms");
        UUID never = party(a, "RETAILER", "Never Checked", null);
        UUID active = party(a, "RETAILER", "Active Chemists", "ACTIVE");
        UUID cancelled = party(a, "RETAILER", "Cancelled Chemists", "CANCELLED");
        UUID suspended = party(a, "CUSTOMER", "Suspended Chemists", "SUSPENDED");
        UUID supplier = party(a, "SUPPLIER", "A Supplier", "ACTIVE");

        get(a, never).andExpect(status().isOk()).andExpect(jsonPath("$.gstStatus").doesNotExist()).andExpect(jsonPath("$.warning").doesNotExist());
        get(a, active).andExpect(status().isOk()).andExpect(jsonPath("$.gstStatus").value("ACTIVE")).andExpect(jsonPath("$.warning").doesNotExist());
        get(a, cancelled).andExpect(status().isOk()).andExpect(jsonPath("$.gstStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.warning").value(org.hamcrest.Matchers.containsString("cancelled")));
        get(a, suspended).andExpect(status().isOk()).andExpect(jsonPath("$.warning").value(org.hamcrest.Matchers.containsString("suspended")));

        get(a, supplier).andExpect(status().isNotFound());
        get(b, cancelled).andExpect(status().isNotFound());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/customers/" + cancelled + "/sale-check"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions get(SignedUp who, UUID id) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/customers/" + id + "/sale-check")
                .header("Authorization", who.bearer()));
    }

    private UUID party(SignedUp who, String type, String name, String gstStatus) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                    values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now);
            if (gstStatus != null) {
                jdbc.update("update party set gst_status = ?, gst_checked_at = now() where id = ?", gstStatus, id);
            }
            return null;
        });
        return id;
    }
}
