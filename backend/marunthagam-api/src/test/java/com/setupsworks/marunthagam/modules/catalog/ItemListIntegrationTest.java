package com.setupsworks.marunthagam.modules.catalog;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

import org.hamcrest.Matchers;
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

/**
 * Medicine list (/masters/items, CAT-01) on PostgreSQL 17: search across name / composition / code with
 * starts-with first, every filter, paging, the options lists, the permission, table constraints, and cross-tenant
 * isolation. Items are inserted directly because the Add medicine page is separate. Synthetic data only (no
 * catalogue copied from DrugDB).
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class ItemListIntegrationTest {

    private static final String URL = "/api/v1/items";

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

    @Test
    void searchFiltersPagesAndOptions() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "items", "items-terms");
        UUID alpha = manufacturer(owner, "Alpha Remedies Ltd");
        UUID beta = manufacturer(owner, "Beta Labs Pvt Ltd");
        manufacturer(owner, "Unused Pharma");
        item(owner, "PARA650", "Paracip 650 Tablet", "Paracetamol (650mg)", alpha, "Tablet", "H", true, true);
        item(owner, null, "Calpol Kids Suspension", "Paracetamol (120mg/5ml)", beta, "Suspension", "OTC", false,
                true);
        item(owner, null, "Amoxa 500 Capsule", "Amoxycillin (500mg)", alpha, "Capsule", null, null, true);
        item(owner, null, "Old Cough Syrup", "Dextromethorphan (10mg/5ml)", beta, "syrup", "H", true, false);

        // Default: active only, by name.
        call(get(URL), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Amoxa 500 Capsule"))
                .andExpect(jsonPath("$.items[0].schedule").doesNotExist())
                .andExpect(jsonPath("$.items[1].manufacturerName").value("Beta Labs Pvt Ltd"))
                .andExpect(jsonPath("$.items[2].scheduleLabel").value("Schedule H"))
                .andExpect(jsonPath("$.items[2].packQuantity").value("15"))
                .andExpect(jsonPath("$.items[2].packLabel").value("strip of 15 tablets"));

        // Search: composition matches too; a name that starts with the text comes first; code works.
        call(get(URL + "?q=paracetamol"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?q=para"), owner)
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Paracip 650 Tablet"));
        call(get(URL + "?q=PARA650"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL).param("q", "%"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_SEARCH_TOO_SHORT"));
        call(get(URL).param("q", "%%"), owner).andExpect(jsonPath("$.totalItems").value(0)); // wildcards are literal

        // Filters.
        call(get(URL + "?manufacturerId=" + alpha), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?dosageForm=SYRUP&status=ALL"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?schedule=H&status=ALL"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?schedule=NONE"), owner)
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Amoxa 500 Capsule"));
        call(get(URL + "?schedule=Q"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_SCHEDULE_UNKNOWN"));
        call(get(URL + "?status=INACTIVE"), owner)
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].active").value(false));
        call(get(URL + "?status=NOPE"), owner).andExpect(status().isBadRequest());

        // Paging.
        call(get(URL + "?size=2"), owner)
                .andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "?size=2&page=1"), owner)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Paracip 650 Tablet"));
        call(get(URL + "?page=2147483647&size=200"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        call(get(URL + "?size=201"), owner).andExpect(status().isBadRequest());

        // Options: only manufacturers in use; dosage forms as typed (one per spelling); the schedule list.
        call(get(URL + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.manufacturers.length()").value(2))
                .andExpect(jsonPath("$.manufacturers[0].name").value("Alpha Remedies Ltd"))
                .andExpect(jsonPath("$.dosageForms.length()").value(4))
                .andExpect(jsonPath("$.schedules[0].code").value("OTC"))
                .andExpect(jsonPath("$.schedules[?(@.code == 'H1')].label").value("Schedule H1"));
    }

    @Test
    void constraintsHoldInTheDatabase() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "itemsdb", "items-terms");
        item(owner, "DUP1", "First", null, null, null, null, null, true);
        // Codes are unique per tenant, ignoring case.
        assertThatThrownBy(() -> item(owner, "dup1", "Second", null, null, null, null, null, true))
                .hasMessageContaining("ux_item_tenant_code");
        // A DrugDB-filled item must say which product it came from.
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, source, created_at, updated_at)
                values (?, ?, 'X', 'DRUGDB', now(), now())""", Uuids.v7(), owner.tenantId())))
                .hasMessageContaining("ck_item_source_id");
    }

    @Test
    void permissionAndAnotherTenantsItems() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "itemsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "itemsb", "items-terms");
        UUID maker = manufacturer(a, "Tenant A Pharma");
        item(a, "AONLY", "Tenant A Tablet", null, maker, "Tablet", "OTC", false, true);

        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?manufacturerId=" + maker), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=tenant"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/options"), b)
                .andExpect(jsonPath("$.manufacturers").isEmpty())
                .andExpect(jsonPath("$.dosageForms").isEmpty())
                .andExpect(jsonPath("$.schedules.length()").value(Matchers.greaterThan(0)));

        // A role without catalog.item.view (Accountant) is refused.
        String accountant = staffBearer(a, "ACCOUNTANT");
        mvc.perform(get(URL).header("Authorization", accountant)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL + "/options").header("Authorization", accountant)).andExpect(status().isForbidden());
        // A billing operator may see the list.
        mvc.perform(get(URL).header("Authorization", staffBearer(a, "BILLING_OPERATOR")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private UUID manufacturer(SignedUp owner, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into manufacturer (id, tenant_id, name, created_at, updated_at) values (?, ?, ?, now(), now())""",
                id, owner.tenantId(), name));
        return id;
    }

    private void item(SignedUp owner, String code, String name, String composition, UUID manufacturerId,
            String dosageForm, String schedule, Boolean rx, boolean active) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, composition, manufacturer_id, dosage_form, pack_type,
                                  pack_quantity, pack_label, schedule, rx_required, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, 'Strip', 15.000, 'strip of 15 tablets', ?, ?, ?, ?, ?)""",
                Uuids.v7(), owner.tenantId(), code, name, composition, manufacturerId, dosageForm, schedule, rx,
                active, now, now));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String json = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(json, "$.accessToken");
    }
}
