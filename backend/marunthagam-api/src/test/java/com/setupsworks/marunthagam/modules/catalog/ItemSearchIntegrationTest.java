package com.setupsworks.marunthagam.modules.catalog;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

/** GET /api/v1/items/search on PostgreSQL 17: name, composition, code and barcode. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=search-terms"
})
@AutoConfigureMockMvc
class ItemSearchIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void findsByNameCompositionCodeAndBarcodeWithinTheBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "searcha", "search-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "searchb", "search-terms");
        UUID dolo = item(a, "D001", "Dolo 650", "Paracetamol 650 mg", true);
        item(a, "C001", "Calpol Dolo", "Paracetamol 500 mg", true);
        item(a, "D002", "Dolo Old", "Paracetamol", false);
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                insert into barcode (id, tenant_id, item_id, code, kind, created_at, updated_at)
                values (?, ?, ?, 'SCAN-123', 'OTHER', now(), now())""", Uuids.v7(), a.tenantId(), dolo));

        // Starts-with first; the inactive one is left out.
        search(a, "dolo").andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Dolo 650"));
        search(a, "paracetamol 500").andExpect(jsonPath("$.items[0].name").value("Calpol Dolo"));
        search(a, "c001").andExpect(jsonPath("$.items[0].code").value("C001"));
        search(a, "scan-123").andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].barcodeMatch").value(true));
        // A wildcard typed by the user is only a character.
        search(a, "%%").andExpect(jsonPath("$.items").isEmpty());
        search(a, "d").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_SEARCH_TOO_SHORT"));
        mvc.perform(get("/api/v1/items/search").param("q", "dolo").param("limit", "21")
                .header("Authorization", a.bearer())).andExpect(status().isBadRequest());

        // Another business sees none of it, by name or by barcode.
        search(b, "dolo").andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        search(b, "scan-123").andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get("/api/v1/items/search").param("q", "dolo")).andExpect(status().isUnauthorized());
    }

    private ResultActions search(SignedUp who, String q) throws Exception {
        return mvc.perform(get("/api/v1/items/search").param("q", q).header("Authorization", who.bearer()));
    }

    private UUID item(SignedUp owner, String code, String name, String composition, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, composition, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, now(), now())""", id, owner.tenantId(), code, name, composition, active));
        return id;
    }
}
