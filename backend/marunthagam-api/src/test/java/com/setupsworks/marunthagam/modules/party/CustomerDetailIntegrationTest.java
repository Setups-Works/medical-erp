package com.setupsworks.marunthagam.modules.party;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
 * Customer details (/masters/customers/[id], PTY-02) on PostgreSQL 17: full shape with state name and ETag, retailers and inactive
 * customers, 404 for unknown / supplier / another tenant's id, permissions and a bad id. Customers are inserted
 * directly because the Add customer page is separate. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CustomerDetailIntegrationTest {

    private static final String URL = "/api/v1/customers/";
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
    void foundWithFullShapeAndEtag() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "custdowner", "items-terms");
        UUID id = insert(owner, "CUSTOMER", "CUS-A", "Alpha Customer", null, "27", "9876543210", null, true);

        call(get(URL + id), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.type").value("CUSTOMER"))
                .andExpect(jsonPath("$.code").value("CUS-A"))
                .andExpect(jsonPath("$.name").value("Alpha Customer"))
                .andExpect(jsonPath("$.stateCode").value("27"))
                .andExpect(jsonPath("$.stateName").value("Maharashtra"))
                .andExpect(jsonPath("$.phone").value("9876543210"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists())
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.partyType").doesNotExist());

        // A retailer opens the same way and keeps its GSTIN and credit days.
        UUID retailer = insert(owner, "RETAILER", "RET-A", "Beta Retailer", GSTIN, "27", null, 30, true);
        call(get(URL + retailer), owner).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("RETAILER"))
                .andExpect(jsonPath("$.gstin").value(GSTIN)).andExpect(jsonPath("$.creditDays").value(30));

        // Optional fields are null, not invented.
        UUID bare = insert(owner, "CUSTOMER", null, "Bare Customer", null, null, null, null, false);
        call(get(URL + bare), owner).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.stateCode").doesNotExist()).andExpect(jsonPath("$.stateName").doesNotExist())
                .andExpect(jsonPath("$.gstin").doesNotExist());
    }

    @Test
    void notFoundCases() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "custdnf", "items-terms");
        UUID supplier = insert(owner, "SUPPLIER", "SUP-1", "Synthetic Supplier", null, null, null, null, true);
        UUID doctor = insert(owner, "DOCTOR", null, "Dr Synthetic", null, null, null, null, true);

        for (UUID id : new UUID[] { UUID.randomUUID(), supplier, doctor }) {
            call(get(URL + id), owner).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));
        }
        call(get(URL + "not-a-uuid"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "custda", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "custdb", "items-terms");
        UUID id = insert(a, "CUSTOMER", "CUS-A", "Tenant A Customer", null, "27", null, null, true);

        // Cross-tenant: tenant B gets the same 404 as for an unknown id.
        call(get(URL + id), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NOT_FOUND"));

        for (String role : new String[] { "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            mvc.perform(get(URL + id).header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Tenant A Customer"));
        }
        mvc.perform(get(URL + id).header("Authorization", staffBearer(a, "INVENTORY_MANAGER")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL + id)).andExpect(status().isUnauthorized());
    }

    /** POS-31: the counter corrects a name, mobile and address; the primary contact follows and nothing else changes. */
    @Test
    void contactIsCorrectedFromTheCounter() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "custcea", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "custceb", "items-terms");
        UUID id = insert(a, "CUSTOMER", "CUS-A", "Alpha Customer", null, "27", "9876543210", null, true);
        insert(a, "CUSTOMER", "CUS-B", "Taken Name", null, "27", null, null, true);
        String address = ",\"address\":{\"type\":\"BILLING\",\"line1\":\"2 Example Street\",\"pincode\":\"600001\",\"stateCode\":\"33\",\"city\":\"Example City\"}";
        String good = "{\"name\":\"Alpha Corrected\",\"mobile\":\"9876500099\"" + address + "}";

        call(change(id, 0, good), b).andExpect(status().isNotFound());
        mvc.perform(change(id, 0, good).header("Authorization", staffBearer(a, "ACCOUNTANT"))).andExpect(status().isForbidden());
        call(change(id, 0, good), a).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.name").value("Alpha Corrected")).andExpect(jsonPath("$.phone").value("9876500099"))
                .andExpect(jsonPath("$.stateCode").value("33"))
                .andExpect(jsonPath("$.profile.contacts[0].mobile").value("9876500099"))
                .andExpect(jsonPath("$.profile.addresses[0].line1").value("2 Example Street"));
        // No address sent: it stays. An old version, a used name and a bad mobile are refused.
        call(change(id, 1, "{\"name\":\"Alpha Again\",\"mobile\":\"9876500099\"}"), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.contacts.length()").value(1))
                .andExpect(jsonPath("$.profile.contacts[0].person").value("Alpha Again"))
                .andExpect(jsonPath("$.profile.addresses[0].city").value("Example City"));
        call(change(id, 1, good), a).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(change(id, 2, "{\"name\":\"taken  name\",\"mobile\":\"9876500099\"}"), a).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARTY_CUSTOMER_NAME_TAKEN"));
        call(change(id, 2, "{\"name\":\"Alpha\",\"mobile\":\"12\"}"), a).andExpect(status().isBadRequest());
        String log = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject(
                "select string_agg(\"after\"::text, ' ') from audit_log where entity_id = ?", String.class, id.toString()));
        assertThat(log).contains("Alpha Again").doesNotContain("9876500099");
    }

    private static MockHttpServletRequestBuilder change(UUID id, long version, String body) {
        return put(URL + id + "/contact").header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private UUID insert(SignedUp who, String type, String code, String name, String gstin, String state,
            String phone, Integer creditDays, boolean active) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, code, name, gstin, state_code, phone, credit_days,
                                   is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, who.tenantId(), type, code, name, gstin, state, phone, creditDays, active, now, now));
        return id;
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
