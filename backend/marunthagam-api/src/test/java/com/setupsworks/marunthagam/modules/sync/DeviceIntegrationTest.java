package com.setupsworks.marunthagam.modules.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * Device registration (/api/v1/sync/devices, AUT-11) on PostgreSQL 17: register, list, rename, retire, If-Match, the
 * name rules in the API and the database, the onboarding step, audit, permission and cross-tenant isolation.
 * Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=device-terms"
})
@AutoConfigureMockMvc
class DeviceIntegrationTest {

    private static final String URL = "/api/v1/sync/devices";
    private static final String AUDIT = "select count(*) from audit_log where entity_type = 'DEVICE'";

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

    record Branches(UUID main, UUID second) {
    }

    @Test
    void registerRenameRetire() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "devowner", "device-terms");
        Branches b = seedBranches(owner);

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.branches.length()").value(2))
                .andExpect(jsonPath("$.branches[0].name").value("Main shop"))
                .andExpect(jsonPath("$.branches[0].headOffice").value(true))
                .andExpect(jsonPath("$.maxCopies").value(5)).andExpect(jsonPath("$.paperSizes.length()").value(5));

        // Register: name trimmed, active, version 0, the Devices step is done.
        String res = call(post(URL).contentType(MediaType.APPLICATION_JSON)
                .content(body(b.main(), "  Counter 1  ")), owner)
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.name").value("Counter 1")).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.branchName").value("Main shop")).andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.lastSyncAt").doesNotExist()).andExpect(jsonPath("$.counterId").doesNotExist())
                .andExpect(jsonPath("$.counterName").doesNotExist()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(res, "$.id"));
        assertThat(count(owner, "select count(*) from onboarding_progress where step = 'DEVICES' and status = 'DONE'"))
                .isEqualTo(1);
        assertThat(count(owner, AUDIT)).isEqualTo(1);

        // The same name at the same branch is taken (ignoring case); another branch may use it.
        postJson(owner, body(b.main(), "counter 1")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_NAME_TAKEN")).andExpect(jsonPath("$.field").value("name"));
        postJson(owner, body(b.second(), "Counter 1")).andExpect(status().isCreated());

        // Field errors: blank, too long, a control character, no branch; an unknown branch has its own code.
        postJson(owner, body(b.main(), "   ")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(owner, body(b.main(), "x".repeat(61))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(owner, body(b.main(), "a\\u0007b")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(owner, "{\"name\":\"No branch\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(owner, body(UUID.randomUUID(), "Ghost")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_BRANCH_INVALID"))
                .andExpect(jsonPath("$.field").value("branchId"));

        // List: newest first with the page envelope.
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].branchName")
                .value("Second shop")).andExpect(jsonPath("$.items[1].name").value("Counter 1"));

        // Rename: needs If-Match; a stale version is a conflict; an unchanged save keeps the version and the audit.
        call(put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content(change("Counter A", true)), owner)
                .andExpect(status().isPreconditionRequired());
        putJson(owner, id, 0, change("Counter A", true)).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.name").value("Counter A"));
        putJson(owner, id, 0, change("Counter B", true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        putJson(owner, id, 1, change("Counter A", true)).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        assertThat(count(owner, AUDIT)).isEqualTo(3);

        // Retire frees the name; making it active again while another active device has it is refused.
        putJson(owner, id, 1, change("Counter A", false)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        postJson(owner, body(b.main(), "counter a")).andExpect(status().isCreated());
        putJson(owner, id, 2, change("Counter A", true)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_NAME_TAKEN"));
        assertThat(count(owner, AUDIT)).isEqualTo(5);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'DEVICE' and action = 'DEACTIVATE'"))
                .isEqualTo(1);
    }

    @Test
    void theDatabaseHoldsTheRulesToo() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "devdb", "device-terms");
        Branches b = seedBranches(owner);
        SignedUp other = CrossTenantSupport.signUp(mvc, "devdb2", "device-terms");
        Branches otherBranches = seedBranches(other);
        String insert = """
                insert into device (id, tenant_id, branch_id, name, status, created_at, updated_at)
                values (?, ?, ?, ?, ?, now(), now())""";
        // Padded name, control character, empty, unknown status, a branch of another tenant, a duplicate active name.
        for (Object[] row : new Object[][] {{" Pad", "ACTIVE", b.main()}, {"a\u0007b", "ACTIVE", b.main()},
                {"", "ACTIVE", b.main()}, {"Fine", "GONE", b.main()}, {"Fine", "ACTIVE", otherBranches.main()}}) {
            assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                    () -> jdbc.update(insert, Uuids.v7(), owner.tenantId(), row[2], row[0], row[1])))
                    .as(String.valueOf(row[0])).isInstanceOf(Exception.class);
        }
        TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update(insert, Uuids.v7(), owner.tenantId(), b.main(), "Till", "ACTIVE"));
        assertThatThrownBy(() -> TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update(insert, Uuids.v7(), owner.tenantId(), b.main(), "TILL", "ACTIVE")))
                .isInstanceOf(Exception.class);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "deva", "device-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "devb", "device-terms");
        Branches branchesA = seedBranches(a);
        Branches branchesB = seedBranches(b);
        UUID idA = UUID.fromString(JsonPath.read(postJson(a, body(branchesA.main(), "Counter 1"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));

        // Another business sees none of it, can't change it, can't register at its branch, and may reuse the name.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/options"), b).andExpect(jsonPath("$.branches[?(@.id == '" + branchesA.main() + "')]").isEmpty());
        putJson(b, idA, 0, change("HACK", true)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_NOT_FOUND"));
        postJson(b, body(branchesA.main(), "Counter 9")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYNC_DEVICE_BRANCH_INVALID"));
        postJson(b, body(branchesB.main(), "Counter 1")).andExpect(status().isCreated());
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(1));
        assertThat(count(b, "select count(*) from device")).isEqualTo(1); // RLS: B's connection sees only its own row

        // A person with no device permission gets 403 everywhere; a branch manager may manage.
        String clerk = staffBearer(a, "BILLING_OPERATOR");
        mvc.perform(get(URL).header("Authorization", clerk)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL + "/options").header("Authorization", clerk)).andExpect(status().isForbidden());
        mvc.perform(post(URL).header("Authorization", clerk).contentType(MediaType.APPLICATION_JSON)
                .content(body(branchesA.main(), "Counter 2"))).andExpect(status().isForbidden());
        mvc.perform(put(URL + "/" + idA).header("Authorization", clerk).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(change("Nope", true))).andExpect(status().isForbidden());
        String manager = staffBearer(a, "BRANCH_MANAGER");
        mvc.perform(post(URL).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                .content(body(branchesA.second(), "Counter 3"))).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/sync/devices").header("Authorization", manager)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2));
        call(get(URL), null).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ helpers

    private static String body(UUID branch, String name) {
        return "{\"branchId\":\"%s\",\"name\":\"%s\"}".formatted(branch, name);
    }

    private static String change(String name, boolean active) {
        return "{\"name\":\"%s\",\"active\":%s}".formatted(name, active);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(who == null ? req : req.header("Authorization", who.bearer()));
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

    /** A company and two branches straight into the tables (the onboarding API is not the point). */
    private Branches seedBranches(SignedUp who) {
        UUID company = Uuids.v7();
        Branches branches = new Branches(Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            branch(who, company, branches.main(), "Main shop", "MAIN", true);
            branch(who, company, branches.second(), "Second shop", "SECOND", false);
            return null;
        });
        return branches;
    }

    private void branch(SignedUp who, UUID company, UUID id, String name, String code, boolean head) {
        jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), company, name, code, head);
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
