package com.setupsworks.marunthagam.modules.tenancy;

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
 * Firms (/admin/firms, PLT-02) on PostgreSQL 17: list and options, adding a firm with its own GSTIN and books, every
 * GSTIN rule (shape, check character, state, PAN, unique in the business), edition from the platform list, the locked
 * registration of the main firm, If-Match, the state/branch rule, switching a firm off, audit, database constraints,
 * permission and cross-tenant isolation. Synthetic data only; the GSTINs are made up but carry valid check characters.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=firms-terms"
})
@AutoConfigureMockMvc
class FirmsIntegrationTest {

    private static final String URL = "/api/v1/firms";
    private static final String MAIN_GSTIN = "33AAJCN0778N1ZZ";
    private static final String KA_GSTIN = "29AAJCN0778N1ZO";
    private static final String TN_GSTIN_2 = "33BBBPK1234C1ZI";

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
    void firmRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "firmowner", "firms-terms");
        UUID mainId = seedMainFirm(owner);

        // The main firm comes first, locked, with its branch and books.
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(mainId.toString()))
                .andExpect(jsonPath("$.items[0].primary").value(true)).andExpect(jsonPath("$.items[0].active").value(true))
                .andExpect(jsonPath("$.items[0].gstin").value(MAIN_GSTIN))
                .andExpect(jsonPath("$.items[0].registrationTypeLabel").value("Regular"))
                .andExpect(jsonPath("$.items[0].edition").value("BOTH"))
                .andExpect(jsonPath("$.items[0].editionLabel").value("Retail and wholesale"))
                .andExpect(jsonPath("$.items[0].branchCount").value(1))
                .andExpect(jsonPath("$.items[0].financialYear").value("2026-27"))
                .andExpect(jsonPath("$.items[0].registrationLocked").value(true));

        call(get(URL + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.registrationTypes[?(@.code == 'REGULAR')].gstinRequired").value(true))
                .andExpect(jsonPath("$.registrationTypes[?(@.code == 'UNREGISTERED')].gstinRequired").value(false))
                .andExpect(jsonPath("$.editions.length()").value(3))
                .andExpect(jsonPath("$.states[?(@.code == '29')]").isNotEmpty())
                .andExpect(jsonPath("$.financialYearStartMonth").value(4));

        // Add a wholesale firm in Karnataka with its own GSTIN and books.
        String res = postJson(owner, create(KA_GSTIN, "REGULAR", "Karnataka Distributors", "AAJCN0778N", "29", "WHOLESALE",
                "2026-04-01", "2026-04-01")).andExpect(status().isCreated()).andExpect(header().string("ETag", "\"0\""))
                .andExpect(jsonPath("$.primary").value(false)).andExpect(jsonPath("$.edition").value("WHOLESALE"))
                .andExpect(jsonPath("$.stateName").isNotEmpty()).andExpect(jsonPath("$.branchCount").value(0))
                .andExpect(jsonPath("$.financialYear").value("2026-27"))
                .andExpect(jsonPath("$.booksStartDate").value("2026-04-01"))
                .andExpect(jsonPath("$.registrationLocked").value(true)).andExpect(jsonPath("$.version").value(0))
                .andReturn().getResponse().getContentAsString();
        UUID ka = UUID.fromString(JsonPath.read(res, "$.id"));
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[1].id").value(ka.toString()));
        assertThat(count(owner, "select count(*) from financial_year where company_id = '" + ka + "'")).isEqualTo(1);

        // The same GSTIN twice in one business is refused; the form's other mistakes name their code.
        postJson(owner, create(KA_GSTIN, "REGULAR", "Again", "AAJCN0778N", "29", "RETAIL", "2026-04-01", "2026-04-01"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_FIRM_GSTIN_TAKEN"));
        postJson(owner, create("29AAJCN0778N1ZA", "REGULAR", "X", "AAJCN0778N", "29", "RETAIL", "2026-04-01", "2026-04-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_GSTIN_INVALID"));
        postJson(owner, create(KA_GSTIN.replace("29", "27") , "REGULAR", "X", "AAJCN0778N", "29", "RETAIL", "2026-04-01", "2026-04-01"))
                .andExpect(status().isBadRequest());
        postJson(owner, create("27DDDPE1111E1ZD", "REGULAR", "X", "DDDPE1111E", "29", "RETAIL", "2026-04-01", "2026-04-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_GSTIN_STATE_MISMATCH"));
        postJson(owner, create("27DDDPE1111E1ZD", "REGULAR", "X", "AAJCN0778N", "27", "RETAIL", "2026-04-01", "2026-04-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_PAN_GSTIN_MISMATCH"));
        postJson(owner, create("not-a-gstin", "REGULAR", "X", "AAJCN0778N", "29", "RETAIL", "2026-04-01", "2026-04-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(owner, create("", "REGULAR", "X", "AAJCN0778N", "29", "RETAIL", "2026-04-01", "2026-04-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_GSTIN_REQUIRED"));
        postJson(owner, create(TN_GSTIN_2, "UNREGISTERED", "X", "BBBPK1234C", "33", "RETAIL", "2026-04-01", "2026-04-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_GSTIN_NOT_ALLOWED"));
        postJson(owner, create("", "NOPE", "X", "AAJCN0778N", "29", "RETAIL", "2026-04-01", "2026-04-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_OPTION_INVALID"));
        postJson(owner, create("", "UNREGISTERED", "X", "AAJCN0778N", "29", "NOPE", "2026-04-01", "2026-04-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_OPTION_INVALID"));
        postJson(owner, create("", "UNREGISTERED", "X", "AAJCN0778N", "99", "RETAIL", "2026-04-01", "2026-04-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_STATE_UNKNOWN"));
        postJson(owner, create("", "UNREGISTERED", "X", "AAJCN0778N", "29", "RETAIL", "2026-05-01", "2026-05-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_FY_START_INVALID"));
        postJson(owner, create("", "UNREGISTERED", "X", "AAJCN0778N", "29", "RETAIL", "2026-04-01", "2027-04-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TENANCY_BOOKS_START_OUTSIDE_FY"));
        // A bad request reports every field, not one at a time.
        postJson(owner, "{\"firm\":{\"registrationType\":\"\",\"legalName\":\"\",\"pan\":\"x\",\"pin\":\"1\"},"
                + "\"financialYearStart\":\"2026-04-01\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        assertThat(count(owner, "select count(*) from company")).isEqualTo(2);

        // An unregistered firm in the same state: no GSTIN, only a PAN.
        UUID plain = UUID.fromString(JsonPath.read(postJson(owner, create("", "UNREGISTERED", "Plain Trading",
                "CCCPD5678D", "33", "RETAIL", "2026-04-01", "2026-04-01")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id"));

        // Changing a firm needs its version; the registration of the main firm and of a GSTIN firm is locked.
        putJson(owner, ka, null, update(KA_GSTIN, "REGULAR", "Karnataka Distributors", "AAJCN0778N", "29", "WHOLESALE"))
                .andExpect(status().isPreconditionRequired());
        putJson(owner, ka, 0L, update(KA_GSTIN, "REGULAR", "Karnataka Distributors", "AAJCN0778N", "29", "BOTH"))
                .andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.edition").value("BOTH")).andExpect(jsonPath("$.version").value(1));
        putJson(owner, ka, 0L, update(KA_GSTIN, "REGULAR", "Karnataka Distributors", "AAJCN0778N", "29", "RETAIL"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        putJson(owner, ka, 1L, update(KA_GSTIN, "REGULAR", "Karnataka Distributors", "AAJCN0778N", "29", "BOTH"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1)); // nothing changed
        putJson(owner, ka, 1L, update(TN_GSTIN_2, "REGULAR", "Karnataka Distributors", "BBBPK1234C", "33", "BOTH"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_FIRM_REGISTRATION_LOCKED"));
        putJson(owner, mainId, 0L, update(MAIN_GSTIN, "REGULAR", "Renamed Medicals", "AAJCN0778N", "33", "BOTH"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_FIRM_REGISTRATION_LOCKED"));
        putJson(owner, mainId, 0L, update(MAIN_GSTIN, "REGULAR", "Test Medicals", "AAJCN0778N", "33", "RETAIL"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.edition").value("RETAIL"));
        // Contact details, with the phone stored as +91 and the e-mail lower-cased.
        putJson(owner, ka, 1L, updateWithContact(KA_GSTIN, "REGULAR", "Karnataka Distributors", "AAJCN0778N", "29", "BOTH",
                "9876543210", "Sales@Example.TEST")).andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+919876543210")).andExpect(jsonPath("$.email").value("sales@example.test"));

        // A firm without a GSTIN may still change its state, until it has a branch (a branch is in its firm's state).
        putJson(owner, plain, 0L, update("", "UNREGISTERED", "Plain Trading", "CCCPD5678D", "29", "RETAIL"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.stateCode").value("29"));
        putJson(owner, plain, 1L, update("29AAJCN0778N1ZO", "REGULAR", "Plain Trading", "AAJCN0778N", "29", "RETAIL"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_FIRM_GSTIN_TAKEN"));
        seedBranch(owner, plain, "PL1");
        putJson(owner, plain, 1L, update("", "UNREGISTERED", "Plain Trading", "CCCPD5678D", "33", "RETAIL"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_FIRM_HAS_BRANCHES"));

        // Switch off: never the main firm, never one with branches; switching back on works.
        putJson(owner, mainId + "/active", 1L, "{\"active\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_FIRM_PRIMARY"));
        putJson(owner, plain + "/active", 1L, "{\"active\":false}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_FIRM_HAS_BRANCHES"));
        putJson(owner, ka + "/active", 2L, "{\"active\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.version").value(3));
        putJson(owner, ka + "/active", 2L, "{\"active\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        putJson(owner, ka + "/active", 3L, "{\"active\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
        putJson(owner, ka + "/active", 4L, "{\"active\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(4)); // already on: no new version

        // Every write is audited, with before / after of what changed.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'COMPANY' and action = 'CREATE'"))
                .isEqualTo(2);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'COMPANY' and action = 'UPDATE'"))
                .isGreaterThanOrEqualTo(4);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'COMPANY' and action = 'DEACTIVATE'"))
                .isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'COMPANY' and action = 'REACTIVATE'"))
                .isEqualTo(1);

        // The database holds the same lines.
        assertDbRejects(owner, "update company set edition = 'NOPE' where id = ?", ka);
        assertDbRejects(owner, "update company set active = false where id = ?", mainId);
        assertDbRejects(owner, "update company set gstin = '" + MAIN_GSTIN + "' where id = ?", ka);
        assertDbRejects(owner, "update company set gstin = '29AAJCN0778N1ZA' where id = ?", ka);
        assertDbRejects(owner, "update company set is_primary = true where id = ?", ka);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "firma", "firms-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "firmb", "firms-terms");
        UUID mainA = seedMainFirm(a);
        String bodyA = create(KA_GSTIN, "REGULAR", "Karnataka Distributors", "AAJCN0778N", "29", "RETAIL", "2026-04-01",
                "2026-04-01");
        UUID firmA = UUID.fromString(JsonPath.read(postJson(a, bodyA).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(), "$.id"));

        // Another business sees none of it, can't change it, and may use the same GSTIN for its own firm.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(0));
        putJson(b, firmA, 0L, update(KA_GSTIN, "REGULAR", "Hacked", "AAJCN0778N", "29", "RETAIL"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TENANCY_FIRM_NOT_FOUND"));
        putJson(b, mainA + "/active", 0L, "{\"active\":false}").andExpect(status().isNotFound());
        postJson(b, bodyA).andExpect(status().isCreated());
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(2));
        Long seen = TenantContext.callAs(b.tenantId(), b.userId(),
                () -> jdbc.queryForObject("select count(*) from company", Long.class));
        assertThat(seen).isEqualTo(1);
        // The database refuses a financial year of one business pointing at another business's firm.
        assertThatThrownBy(() -> TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.update("""
                insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at,
                                            updated_at)
                values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""", Uuids.v7(),
                b.tenantId(), firmA))).isInstanceOf(Exception.class);

        // Only the owner has the firm permissions: a branch manager and a pharmacist get 403 on every endpoint.
        for (String role : new String[] {"BRANCH_MANAGER", "PHARMACIST"}) {
            String staff = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", staff)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(URL + "/options").header("Authorization", staff)).andExpect(status().isForbidden());
            mvc.perform(post(URL).header("Authorization", staff).contentType(MediaType.APPLICATION_JSON).content(bodyA))
                    .andExpect(status().isForbidden());
            mvc.perform(put(URL + "/" + firmA).header("Authorization", staff).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(update(KA_GSTIN, "REGULAR", "X", "AAJCN0778N", "29", "RETAIL")))
                    .andExpect(status().isForbidden());
            mvc.perform(put(URL + "/" + firmA + "/active").header("Authorization", staff).header("If-Match", "\"0\"")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    /** The main firm onboarding would have made, plus its head-office branch and 2026-27 books, straight into the tables. */
    private UUID seedMainFirm(SignedUp who) {
        UUID company = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, is_primary, registration_type, gstin, legal_name, pan, address_line1,
                                         pin, city, state_code, created_at, updated_at)
                    values (?, ?, true, 'REGULAR', ?, 'Test Medicals', 'AAJCN0778N', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId(), MAIN_GSTIN);
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                        state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    Uuids.v7(), who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""", Uuids.v7(),
                    who.tenantId(), company);
            return null;
        });
        return company;
    }

    private void seedBranch(SignedUp who, UUID company, String code) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                    state_code, created_at, updated_at)
                select ?, tenant_id, id, 'Shop', ?, false, '1 Test Street', '600001', 'Chennai', state_code, now(), now()
                  from company where id = ?""", Uuids.v7(), code, company));
    }

    private static String firmBody(String gstin, String type, String legalName, String pan, String state, String edition,
            String phone, String email) {
        return """
                {"registrationType":"%s","gstin":"%s","legalName":"%s","pan":"%s","addressLine1":"2 Test Road",
                 "pin":"560001","city":"Bengaluru","stateCode":"%s","edition":"%s"%s%s}"""
                .formatted(type, gstin, legalName, pan, state, edition,
                        phone == null ? "" : ",\"phone\":\"" + phone + "\"",
                        email == null ? "" : ",\"email\":\"" + email + "\"");
    }

    private static String create(String gstin, String type, String legalName, String pan, String state, String edition,
            String fyStart, String booksStart) {
        return "{\"firm\":%s,\"financialYearStart\":\"%s\",\"booksStartDate\":\"%s\"}".formatted(
                firmBody(gstin, type, legalName, pan, state, edition, null, null), fyStart, booksStart);
    }

    private static String update(String gstin, String type, String legalName, String pan, String state, String edition) {
        return firmBody(gstin, type, legalName, pan, state, edition, null, null);
    }

    private static String updateWithContact(String gstin, String type, String legalName, String pan, String state,
            String edition, String phone, String email) {
        return firmBody(gstin, type, legalName, pan, state, edition, phone, email);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String json) throws Exception {
        return call(post(URL).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions putJson(SignedUp who, UUID id, Long version, String json) throws Exception {
        return putJson(who, id.toString(), version, json);
    }

    private ResultActions putJson(SignedUp who, String path, Long version, String json) throws Exception {
        MockHttpServletRequestBuilder req = put(URL + "/" + path).contentType(MediaType.APPLICATION_JSON).content(json);
        if (version != null) {
            req.header("If-Match", "\"" + version + "\"");
        }
        return call(req, who);
    }

    private long count(SignedUp who, String sql) {
        Long n = TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
        return n == null ? 0 : n;
    }

    private void assertDbRejects(SignedUp who, String sql, UUID id) {
        assertThatThrownBy(() -> TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update(sql, id)))
                .as(sql).isInstanceOf(Exception.class);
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
