package com.setupsworks.marunthagam.modules.purchase;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The purchase import mapping (/purchase/import, PUR-04): remembered per supplier, checked, and tenant isolated. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PurchaseImportMappingIntegrationTest {

    private static final String URL = "/api/v1/purchase-import/mappings/{supplierId}";
    private static final String COLUMNS = "\"columns\":{\"supplierCode\":\"Code\",\"batchNo\":\"Batch\","
            + "\"expiry\":\"Exp\",\"qty\":\"Qty\",\"rate\":\"Rate\",\"mrp\":\"MRP\"}";

    @Test
    void columnsAndItemCodesAreRememberedPerSupplierWithinOneBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "pima", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "pimb", "items-terms");
        UUID supplier = supplier(a, "Anand Pharma");
        UUID other = supplier(a, "Bala Pharma");
        UUID tablet = item(a, "Tablet A", true);
        UUID syrup = item(a, "Syrup B", true);
        UUID off = item(a, "Old C", false);
        UUID theirs = item(b, "Their D", true);
        String url = URL.replace("{supplierId}", supplier.toString());

        call(get(url), a.bearer(), null).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.fields[0].key").value("supplierCode"));
        call(put(url), a.bearer(), "{" + COLUMNS + ",\"items\":[{\"supplierCode\":\" ANA-1 \",\"itemId\":\"" + tablet + "\"}]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].supplierCode").value("ana-1"))
                .andExpect(jsonPath("$.items[0].itemName").value("Tablet A"))
                .andExpect(jsonPath("$.items[0].usable").value(true))
                .andExpect(jsonPath("$.columns.batchNo").value("Batch"));
        // A second save changes a code and keeps the others.
        call(put(url), a.bearer(), "{" + COLUMNS + ",\"items\":[{\"supplierCode\":\"ana-2\",\"itemId\":\"" + syrup + "\"}]}")
                .andExpect(jsonPath("$.items.length()").value(2));
        call(get(URL.replace("{supplierId}", other.toString())), a.bearer(), null).andExpect(jsonPath("$.items").isEmpty());

        for (String bad : new String[] {
                "{\"columns\":{\"supplierCode\":\"Code\"}}",
                "{" + COLUMNS.replace("\"Exp\"", "\"Batch\"") + "}",
                "{" + COLUMNS.replace("\"mrp\":\"MRP\"", "\"mrp\":\"MRP\",\"colour\":\"X\"") + "}",
                "{" + COLUMNS + ",\"items\":[{\"supplierCode\":\"x\",\"itemId\":\"" + off + "\"}]}",
                "{" + COLUMNS + ",\"items\":[{\"supplierCode\":\"x\",\"itemId\":\"" + theirs + "\"}]}" }) {
            call(put(url), a.bearer(), bad).andExpect(status().isBadRequest());
        }
        // Another business can't read or write it; a billing operator can't either.
        call(get(url), b.bearer(), null).andExpect(status().isNotFound());
        call(put(url), b.bearer(), "{" + COLUMNS + "}").andExpect(status().isNotFound());
        call(get(url), staffBearer(a, "BILLING_OPERATOR"), null).andExpect(status().isForbidden());
        Integer codes = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject(
                "select count(*) from supplier_item_map", Integer.class));
        assertThat(codes).isEqualTo(2);
    }

    private UUID supplier(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, now(), now())""", id, who.tenantId(), name));
        return id;
    }

    private UUID item(SignedUp who, String name, boolean active) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, now(), now())""", id, who.tenantId(), name, active));
        return id;
    }

    private ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req.header("Authorization", bearer));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AppUserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    EmailSender emailSender;
}
