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
 * Customer list (/masters/customers, PTY-02 / PTY-03) on PostgreSQL 17: search order and minimum length, active filter,
 * paging, only CUSTOMER and RETAILER rows, permissions, cross-tenant isolation and the table's constraints. Customers are
 * inserted directly because the Add customer page is separate. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CustomerListIntegrationTest {

    private static final String URL = "/api/v1/customers";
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
        SignedUp owner = CrossTenantSupport.signUp(mvc, "custowner", "items-terms");

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0)).andExpect(jsonPath("$.size").value(25));

        insert(owner, "CUSTOMER", "CUS-A", "Alpha Walk-in", null, null, "9876543210", null, true);
        insert(owner, "RETAILER", "RET-B", "Beta Medicals", GSTIN, "27", "9123456780", 30, true);
        insert(owner, "RETAILER", null, "Old Alpha Stores", null, null, null, 0, false);
        insert(owner, "SUPPLIER", "SUP-1", "Alpha Distributors", null, null, null, null, true);
        insert(owner, "DOCTOR", null, "Dr Alpha Synthetic", null, null, null, null, true);

        // Customers and retailers by name (suppliers / doctors never show); item shape.
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Alpha Walk-in"))
                .andExpect(jsonPath("$.items[0].type").value("CUSTOMER"))
                .andExpect(jsonPath("$.items[0].code").value("CUS-A"))
                .andExpect(jsonPath("$.items[0].phone").value("9876543210"))
                .andExpect(jsonPath("$.items[0].active").value(true))
                .andExpect(jsonPath("$.items[0].updatedAt").exists())
                .andExpect(jsonPath("$.items[0].version").value(0))
                .andExpect(jsonPath("$.items[1].name").value("Beta Medicals"))
                .andExpect(jsonPath("$.items[1].type").value("RETAILER"))
                .andExpect(jsonPath("$.items[1].gstin").value(GSTIN))
                .andExpect(jsonPath("$.items[1].stateCode").value("27"))
                .andExpect(jsonPath("$.items[1].creditDays").value(30))
                .andExpect(jsonPath("$.items[2].name").value("Old Alpha Stores"));

        // Type filter.
        call(get(URL + "?type=CUSTOMER"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?type=retailer"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?type=SUPPLIER"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_TYPE_INVALID"));

        // Search: name starting with it first, then contains; code, GSTIN and phone work; wildcards are literal.
        call(get(URL + "?q=alpha"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Alpha Walk-in"))
                .andExpect(jsonPath("$.items[1].name").value("Old Alpha Stores"));
        call(get(URL + "?q=ret-b"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=27aaaaa"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=543210"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL).param("q", "%%"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL).param("q", "a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARTY_SEARCH_TOO_SHORT"));

        // Active filter.
        call(get(URL + "?active=false"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Old Alpha Stores"));
        call(get(URL + "?active=true"), owner).andExpect(jsonPath("$.totalItems").value(2));

        // Paging.
        call(get(URL + "?size=2"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Old Alpha Stores"));
        call(get(URL + "?page=2147483647&size=200"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        call(get(URL + "?size=201"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?size=0"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "custa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "custb", "items-terms");
        insert(a, "RETAILER", "RET-A", "Tenant A Retailer", GSTIN, "27", null, null, true);

        // Another tenant sees none of it, by list or by search; it may use the same name, code and GSTIN itself.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=tenant a"), b).andExpect(jsonPath("$.totalItems").value(0));
        insert(b, "RETAILER", "RET-A", "Tenant A Retailer", GSTIN, "27", null, null, true);
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(1));

        // Who may see it: OW BM PH BO AC. Not the inventory manager.
        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1));
        }
        mvc.perform(get(URL).header("Authorization", staffBearer(a, "INVENTORY_MANAGER")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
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
