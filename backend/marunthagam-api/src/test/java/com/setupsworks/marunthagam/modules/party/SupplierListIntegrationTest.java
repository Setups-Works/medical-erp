package com.setupsworks.marunthagam.modules.party;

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
 * Supplier list (/masters/suppliers, PTY-01) on PostgreSQL 17: search order and minimum length, active filter,
 * paging, only SUPPLIER rows, permissions, cross-tenant isolation and the table's constraints. Suppliers are
 * inserted directly because the Add supplier page is separate. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SupplierListIntegrationTest {

    private static final String URL = "/api/v1/suppliers";
    private static final String GSTIN = "27AAAAA0000A1Z5";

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
    void listSearchFilterAndPaging() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "suppowner", "items-terms");

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0)).andExpect(jsonPath("$.size").value(25));

        insert(owner, "SUPPLIER", "SUP-A", "Alpha Distributors", GSTIN, "27", "9876543210", 30, true);
        insert(owner, "SUPPLIER", "SUP-B", "Beta Pharma Traders", null, null, null, null, true);
        insert(owner, "SUPPLIER", null, "Old Alpha Agency", null, null, "9123456780", 0, false);
        insert(owner, "CUSTOMER", "CUS-1", "Alpha Customer", null, null, null, null, true);
        insert(owner, "DOCTOR", null, "Dr Alpha Synthetic", null, null, null, null, true);

        // All suppliers by name (customers / doctors never show); item shape.
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.items[0].code").value("SUP-A"))
                .andExpect(jsonPath("$.items[0].gstin").value(GSTIN))
                .andExpect(jsonPath("$.items[0].stateCode").value("27"))
                .andExpect(jsonPath("$.items[0].phone").value("9876543210"))
                .andExpect(jsonPath("$.items[0].creditDays").value(30))
                .andExpect(jsonPath("$.items[0].active").value(true))
                .andExpect(jsonPath("$.items[0].updatedAt").exists())
                .andExpect(jsonPath("$.items[0].version").value(0))
                .andExpect(jsonPath("$.items[1].name").value("Beta Pharma Traders"))
                .andExpect(jsonPath("$.items[1].gstin").doesNotExist())
                .andExpect(jsonPath("$.items[2].name").value("Old Alpha Agency"));

        // Search: name starting with it first, then contains; code, GSTIN and phone work; wildcards are literal.
        call(get(URL + "?q=alpha"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.items[1].name").value("Old Alpha Agency"));
        call(get(URL + "?q=sup-b"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=27aaaaa"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=543210"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL).param("q", "%%"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL).param("q", "a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_SEARCH_TOO_SHORT"));

        // Active filter.
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Old Alpha Agency"))
                .andExpect(jsonPath("$.items[0].creditDays").value(0));
        call(get(URL + "?active=true"), owner).andExpect(jsonPath("$.totalItems").value(2));

        // Paging.
        call(get(URL + "?size=2"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Old Alpha Agency"));
        call(get(URL + "?page=2147483647&size=200"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        call(get(URL + "?size=201"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=0"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "suppa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "suppb", "items-terms");
        insert(a, "SUPPLIER", "SUP-A", "Tenant A Supplier", GSTIN, "27", null, null, true);

        // Another tenant sees none of it, by list or by search; it may use the same name, code and GSTIN itself.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=tenant a"), b).andExpect(jsonPath("$.totalItems").value(0));
        insert(b, "SUPPLIER", "SUP-A", "Tenant A Supplier", GSTIN, "27", null, null, true);
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(1));

        // Who may see it: OW BM IM AC. Not the billing operator or the pharmacist.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "ACCOUNTANT" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1));
        }
        for (String role : new String[] { "BILLING_OPERATOR", "PHARMACIST" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void databaseHoldsTheShape() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "suppdb", "items-terms");
        insert(owner, "SUPPLIER", "SUP-1", "Shape Supplier", GSTIN, "27", "9876543210", 10, true);

        // Bad GSTIN, phone, type, code, name, state, credit days.
        refused(owner, "SUPPLIER", "X1", "Bad Gstin", "27AAAAA0000A1Z", null, null, null);
        refused(owner, "SUPPLIER", "X2", "Bad Gstin Lower", "27aaaaa0000a1z5", null, null, null);
        refused(owner, "SUPPLIER", "X3", "Bad Phone", null, null, "5876543210", null);
        refused(owner, "SUPPLIER", "X4", "Short Phone", null, null, "98765", null);
        refused(owner, "VENDOR", "X5", "Bad Type", null, null, null, null);
        refused(owner, "SUPPLIER", "bad code!", "Bad Code", null, null, null, null);
        refused(owner, "SUPPLIER", "X6", "   ", null, null, null, null);
        refused(owner, "SUPPLIER", "X7", "Bad\u0007Name", null, null, null, null);
        refused(owner, "SUPPLIER", "X8", "Unknown State", null, "99", null, null);
        refused(owner, "SUPPLIER", "X9", "Negative Credit", null, null, null, -1);

        // Duplicates: name (ignoring case and spacing, same type), code (any case, any type), GSTIN (same type).
        refused(owner, "SUPPLIER", "Y1", "  SHAPE   supplier ", null, null, null, null);
        refused(owner, "SUPPLIER", "sup-1", "Other Name", null, null, null, null);
        refused(owner, "CUSTOMER", "SUP-1", "Customer Same Code", null, null, null, null);
        refused(owner, "SUPPLIER", "Y2", "Other Gstin Holder", GSTIN, null, null, null);

        // Allowed: the same name and GSTIN as a customer.
        insert(owner, "CUSTOMER", null, "Shape Supplier", GSTIN, null, null, null, true);
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private void insert(SignedUp who, String type, String code, String name, String gstin, String state,
            String phone, Integer creditDays, boolean active) {
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, code, name, gstin, state_code, phone, credit_days,
                                   is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                Uuids.v7(), who.tenantId(), type, code, name, gstin, state, phone, creditDays, active, now, now));
    }

    private void refused(SignedUp who, String type, String code, String name, String gstin, String state,
            String phone, Integer creditDays) {
        assertThatThrownBy(() -> insert(who, type, code, name, gstin, state, phone, creditDays, true))
                .as("%s %s %s", type, code, name).isInstanceOf(Exception.class);
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
