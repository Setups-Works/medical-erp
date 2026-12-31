package com.setupsworks.marunthagam.modules.compliance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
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
 * Pharmacist master (/compliance/pharmacists, CMP-04) on PostgreSQL 17: registration + council unique together,
 * branch of the tenant, valid-until mark, search / status / branch filters, If-Match updates, audit, database
 * constraints, permissions and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PharmacistIntegrationTest {

    private static final java.time.ZoneId DAY = java.time.ZoneId.of("Asia/Kolkata");
    private static final String URL = "/api/v1/pharmacists";
    private static final String FULL = """
            {"name":"  Test   Priya ","regNo":"TNPC 1001","councilState":"33","qualification":"B.Pharm",
             "phone":"9876500001","notes":"Morning shift"}""";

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
    void pharmacistRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "phowner", "items-terms");
        UUID branch = branch(owner, "MAIN");
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.summary.active").value(0));
        call(get(URL + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.states[?(@.code == '33')].name").value("Tamil Nadu"))
                .andExpect(jsonPath("$.branches[0].id").value(branch.toString()))
                .andExpect(jsonPath("$.limits.expiryWarningDays").value(60));

        UUID priya = id(postJson(owner, FULL).andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.name").value("Test Priya"))
                .andExpect(jsonPath("$.regNo").value("TNPC 1001"))
                .andExpect(jsonPath("$.councilStateName").value("Tamil Nadu"))
                .andExpect(jsonPath("$.branchId").isEmpty()).andExpect(jsonPath("$.expiry").isEmpty())
                .andExpect(jsonPath("$.status").value("ACTIVE")));
        call(get(URL + "/" + priya), owner).andExpect(status().isOk()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.qualification").value("B.Pharm"));
        String soon = LocalDate.now(DAY).plusDays(10).toString();
        UUID mani = id(postJson(owner, "{\"name\":\"Test Mani\",\"regNo\":\"TNPC 2002\",\"councilState\":\"33\","
                + "\"branchId\":\"" + branch + "\",\"validUntil\":\"" + soon + "\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.branchName").value("Main shop"))
                .andExpect(jsonPath("$.expiry").value("EXPIRING")));
        id(postJson(owner, "{\"name\":\"Test Old\",\"regNo\":\"TNPC 3003\",\"councilState\":\"33\","
                + "\"validUntil\":\"" + LocalDate.now(DAY).minusDays(1) + "\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.expiry").value("EXPIRED")));
        call(get(URL), owner).andExpect(jsonPath("$.summary.active").value(3))
                .andExpect(jsonPath("$.summary.expiring").value(1)).andExpect(jsonPath("$.summary.expired").value(1));

        // Registration + council are unique together, ignoring case and spaces; another council is free.
        postJson(owner, "{\"name\":\"Test Copy\",\"regNo\":\"tnpc1001\",\"councilState\":\"33\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_PHARMACIST_REGISTRATION_TAKEN"))
                .andExpect(jsonPath("$.field").value("regNo"));
        postJson(owner, "{\"name\":\"Test Kerala\",\"regNo\":\"TNPC 1001\",\"councilState\":\"32\"}")
                .andExpect(status().isCreated());

        // Required fields, states from the table, a branch of this tenant, a sane date.
        postJson(owner, "{\"name\":\"Test X\",\"regNo\":\"1\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'councilState')].message")
                        .value("Choose the state council."));
        postJson(owner, "{\"name\":\"Test X\",\"regNo\":\"1\",\"councilState\":\"00\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_STATE_UNKNOWN"));
        postJson(owner, "{\"name\":\"Test X\",\"regNo\":\"1\",\"councilState\":\"33\",\"branchId\":\""
                + UUID.randomUUID() + "\"}").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BRANCH_UNAVAILABLE"));
        postJson(owner, "{\"name\":\"Test X\",\"regNo\":\"1\",\"councilState\":\"33\",\"validUntil\":\"1900-01-01\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_PHARMACIST_DATE_INVALID"))
                .andExpect(jsonPath("$.field").value("validUntil"));
        postJson(owner, "{\"name\":\" \",\"regNo\":\"a\\nb\",\"councilState\":\"33\",\"phone\":\"12345\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].message").value("Enter the pharmacist's name."))
                .andExpect(jsonPath("$.errors[?(@.field == 'phone')].code").value("PATTERN"));

        // Search, status and branch filters; wildcards are literal.
        call(get(URL + "?q=priya"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?q=tnpc 1001"), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL + "?q=%25%25"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_SEARCH_TOO_SHORT"));
        call(get(URL + "?status=BOGUS"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_PHARMACIST_STATUS_INVALID"));
        call(get(URL + "?branchId=" + branch), owner).andExpect(jsonPath("$.totalItems").value(4)); // all-branch too
        call(get(URL + "?size=2&page=1"), owner).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "?size=101"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?page=2147483647&size=100"), owner).andExpect(jsonPath("$.items.length()").value(0));

        // Update under If-Match; deactivating goes through it; an unchanged save keeps the version, no audit.
        String off = "{\"name\":\"Test Mani\",\"regNo\":\"TNPC 2002\",\"councilState\":\"33\",\"branchId\":\""
                + branch + "\",\"validUntil\":\"" + soon + "\",\"active\":false}";
        putJson(owner, mani, 0, off).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.status").value("INACTIVE")).andExpect(jsonPath("$.expiry").isEmpty());
        long audits = count(owner, "select count(*) from audit_log where entity_type = 'PHARMACIST'");
        putJson(owner, mani, 1, off).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""));
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'PHARMACIST'"))
                .isEqualTo(audits).isEqualTo(5);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'PHARMACIST' "
                + "and action = 'UPDATE' and before is not null")).isEqualTo(1);
        putJson(owner, mani, 0, off).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        call(put(URL + "/" + mani).contentType(MediaType.APPLICATION_JSON).content(off), owner)
                .andExpect(status().isPreconditionRequired());
        putJson(owner, mani, 1, off.replace("TNPC 2002", "tnpc1001")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_PHARMACIST_REGISTRATION_TAKEN"));
        // Reactivate, and a pharmacist keeps its own number on update.
        putJson(owner, mani, 1, off.replace("false", "true")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        putJson(owner, priya, 0, FULL.replace("B.Pharm", "D.Pharm")).andExpect(status().isOk());
        call(get(URL + "?status=INACTIVE"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?status=ALL"), owner).andExpect(jsonPath("$.totalItems").value(4));

        // The database holds the rules too.
        for (String sql : new String[] {
                "update pharmacist set name = '  ' where id = ?",
                "update pharmacist set reg_no = '' where id = ?",
                "update pharmacist set council_state = null where id = ?",
                "update pharmacist set phone = '123' where id = ?",
                "update pharmacist set notes = repeat('x', 201) where id = ?",
                "update pharmacist set branch_id = gen_random_uuid() where id = ?" }) {
            assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                    () -> jdbc.update(sql, priya))).as(sql).isInstanceOf(Exception.class);
        }
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "phsa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "phsb", "items-terms");
        UUID branchA = branch(a, "MAIN");
        UUID idA = id(postJson(a, FULL).andExpect(status().isCreated()));

        // Another tenant sees none of it, gets 404 on read and change, may record the same registration itself,
        // and cannot point at this tenant's branch.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?q=priya"), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/" + idA), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_PHARMACIST_NOT_FOUND"));
        putJson(b, idA, 0, FULL).andExpect(status().isNotFound());
        call(get(URL + "/options"), b).andExpect(jsonPath("$.branches.length()").value(0));
        postJson(b, FULL).andExpect(status().isCreated());
        postJson(b, FULL.replace("TNPC 1001", "TNPC 7").replace("\"phone\"", "\"branchId\":\"" + branchA
                + "\",\"phone\"")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COMPLIANCE_BRANCH_UNAVAILABLE"));
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1));

        // Branch manager: view only. Pharmacist and others: nothing. No token: 401.
        String manager = staffBearer(a, "BRANCH_MANAGER");
        mvc.perform(get(URL).header("Authorization", manager)).andExpect(status().isOk());
        mvc.perform(get(URL + "/options").header("Authorization", manager)).andExpect(status().isOk());
        mvc.perform(get(URL + "/" + idA).header("Authorization", manager)).andExpect(status().isOk());
        mvc.perform(post(URL).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                .content(FULL.replace("TNPC 1001", "TNPC 9"))).andExpect(status().isForbidden());
        mvc.perform(put(URL + "/" + idA).header("Authorization", manager).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(FULL)).andExpect(status().isForbidden());
        for (String role : new String[] { "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(URL + "/options").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get(URL + "/" + idA).header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(post(URL).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content(FULL)).andExpect(status().isForbidden());
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(FULL))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private static UUID id(ResultActions result) throws Exception {
        return UUID.fromString(JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String json) throws Exception {
        return call(post(URL).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions putJson(SignedUp who, UUID id, long version, String json) throws Exception {
        return call(put(URL + "/" + id).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON)
                .content(json), who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private UUID branch(SignedUp owner, String code) {
        UUID company = Uuids.v7();
        UUID branch = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Synthetic Test Pharmacy', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', ?, ?)
                    """, company, owner.tenantId(), now, now);
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', ?, true, '1 Test Street', '600001', 'Chennai', '33', ?, ?)
                    """, branch, owner.tenantId(), company, code, now, now);
            return null;
        });
        return branch;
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
