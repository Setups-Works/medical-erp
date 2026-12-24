package com.setupsworks.marunthagam.modules.party;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
 * Supplier details (/masters/suppliers/[id], PTY-01) on PostgreSQL 17: full shape with state name and ETag, inactive
 * suppliers, 404 for unknown / customer / another tenant's id, permissions and a bad id. Suppliers are inserted
 * directly because the Add supplier page is separate. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SupplierDetailIntegrationTest {

    private static final String URL = "/api/v1/suppliers/";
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
        SignedUp owner = CrossTenantSupport.signUp(mvc, "supdowner", "items-terms");
        UUID id = insert(owner, "SUPPLIER", "SUP-A", "Alpha Distributors", GSTIN, "27", "9876543210", 30, true);

        call(get(URL + id), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.code").value("SUP-A"))
                .andExpect(jsonPath("$.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.gstin").value(GSTIN))
                .andExpect(jsonPath("$.stateCode").value("27"))
                .andExpect(jsonPath("$.stateName").value("Maharashtra"))
                .andExpect(jsonPath("$.phone").value("9876543210"))
                .andExpect(jsonPath("$.creditDays").value(30))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists())
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.partyType").doesNotExist());

        // Optional fields are null, not invented.
        UUID bare = insert(owner, "SUPPLIER", null, "Bare Supplier", null, null, null, null, false);
        call(get(URL + bare), owner).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.stateCode").doesNotExist()).andExpect(jsonPath("$.stateName").doesNotExist())
                .andExpect(jsonPath("$.gstin").doesNotExist());
    }

    @Test
    void notFoundCases() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "supdnf", "items-terms");
        UUID customer = insert(owner, "CUSTOMER", "CUS-1", "Synthetic Customer", null, null, null, null, true);
        UUID doctor = insert(owner, "DOCTOR", null, "Dr Synthetic", null, null, null, null, true);

        for (UUID id : new UUID[] { UUID.randomUUID(), customer, doctor }) {
            call(get(URL + id), owner).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        }
        call(get(URL + "not-a-uuid"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "supda", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "supdb", "items-terms");
        UUID id = insert(a, "SUPPLIER", "SUP-A", "Tenant A Supplier", GSTIN, "27", null, null, true);

        // Cross-tenant: tenant B gets the same 404 as for an unknown id.
        call(get(URL + id), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));

        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "ACCOUNTANT" }) {
            mvc.perform(get(URL + id).header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Tenant A Supplier"));
        }
        for (String role : new String[] { "BILLING_OPERATOR", "PHARMACIST" }) {
            mvc.perform(get(URL + id).header("Authorization", staffBearer(a, role))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(URL + id)).andExpect(status().isUnauthorized());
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
