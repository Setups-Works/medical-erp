package com.setupsworks.marunthagam.modules.compliance;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.security.TenantContext;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

/** CMP-10 and ADM-01: a new business sees no other business's stock or keys (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=controlled-terms"
})
@AutoConfigureMockMvc
class ControlledStockIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void recordsArePerBusiness() throws Exception {
        String token = CrossTenantSupport.signUp(mvc, "controlled", "controlled-terms").bearer();
        mvc.perform(get("/api/v1/compliance/controlled-stock").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get("/api/v1/payment-gateway").header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(false));
    }

    /** The balance counts what happened before the period; medicines on no restricted schedule stay out. */
    @Test
    void movementsCarryTheRunningBalanceAndStayInTheirBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "controlleda", "controlled-terms");
        String other = CrossTenantSupport.signUp(mvc, "controlledb", "controlled-terms").bearer();
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())", company, a.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())", branch, a.tenantId(), company);
            UUID watched = batch(a, branch, "Sample controlled", "H1");
            move(a, branch, watched, "10", "OPENING", "2026-10-31T10:00:00+05:30");
            move(a, branch, watched, "-4", "SALE", "2026-11-01T00:30:00+05:30"); // 31 October in UTC
            move(a, branch, watched, "2.5", "SALES_RETURN", "2026-11-30T23:30:00+05:30");
            move(a, branch, watched, "-1", "SALE", "2026-12-01T00:10:00+05:30");
            move(a, branch, batch(a, branch, "Sample ordinary", "H"), "7", "OPENING", "2026-11-10T10:00:00+05:30");
            return null;
        });
        String url = "/api/v1/compliance/controlled-stock?from=2026-11-01&to=2026-11-30";
        mvc.perform(get(url).header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.items[0].date").value("2026-11-01"))
                .andExpect(jsonPath("$.items[0].branch").value("Main shop"))
                .andExpect(jsonPath("$.items[0].item").value("Sample controlled"))
                .andExpect(jsonPath("$.items[0].schedule").value("H1")).andExpect(jsonPath("$.items[0].batchNo").value("B1"))
                .andExpect(jsonPath("$.items[0].type").value("SALE")).andExpect(jsonPath("$.items[0].inward").doesNotExist())
                .andExpect(jsonPath("$.items[0].outward").value(4.0)).andExpect(jsonPath("$.items[0].balance").value(6.0))
                .andExpect(jsonPath("$.items[1].date").value("2026-11-30"))
                .andExpect(jsonPath("$.items[1].inward").value(2.5)).andExpect(jsonPath("$.items[1].outward").doesNotExist())
                .andExpect(jsonPath("$.items[1].balance").value(8.5));
        mvc.perform(get(url + "&schedule=X").header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get(url).header("Authorization", other)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    private UUID batch(SignedUp who, UUID branch, String name, String schedule) {
        UUID item = Uuids.v7();
        UUID batch = Uuids.v7();
        jdbc.update("insert into item (id, tenant_id, name, schedule, is_active, created_at, updated_at) values (?, ?, ?, ?, true, now(), now())", item, who.tenantId(), name, schedule);
        jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, created_at, updated_at) values (?, ?, ?, ?, 'B1', '2028-12-31', 20, now(), now())", batch, who.tenantId(), branch, item);
        return batch;
    }

    private void move(SignedUp who, UUID branch, UUID batch, String qty, String type, String at) {
        jdbc.update("insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type, occurred_at, created_at) values (?, ?, ?, ?, ?::numeric, ?, ?::timestamptz, now())", Uuids.v7(), who.tenantId(), branch, batch, qty, type, at);
    }
}
