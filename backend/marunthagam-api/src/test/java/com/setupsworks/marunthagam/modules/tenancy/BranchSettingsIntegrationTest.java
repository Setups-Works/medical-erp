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
 * Branch settings (/admin/branches, PLT-03) on PostgreSQL 17: list with firm and licences, adding a branch to a firm
 * (its state is the firm's), unique code, If-Match, changing contact and address, the branch's own licences and their
 * rules, audit, database constraints, permissions (a branch manager may look only) and cross-tenant isolation.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=branches-terms"
})
@AutoConfigureMockMvc
class BranchSettingsIntegrationTest {

    private static final String URL = "/api/v1/branches";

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

    /** A business's firms (main in Tamil Nadu, one in Karnataka, one switched off) and its head-office branch. */
    record Firms(UUID main, UUID karnataka, UUID off, UUID head) {
    }

    @Test
    void aBranchIsSwitchedOffOnlyWhenEmptyAndThenTakesNoDocument() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "branchoff", "branches-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "branchoffx", "branches-terms");
        Firms firms = seedFirms(owner);
        UUID shop = UUID.fromString(JsonPath.read(postJson(owner, create(firms.main(), "Closing shop", "CLS", null, null))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.active").value(true)).andReturn().getResponse().getContentAsString(), "$.id"));
        String off = "{\"active\":false}";
        call(put(URL + "/" + firms.head() + "/status").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(off), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_BRANCH_IS_HEAD_OFFICE"));
        call(put(URL + "/" + shop + "/status").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(off), other)
                .andExpect(status().isNotFound());

        // An open cash shift keeps it open.
        com.setupsworks.marunthagam.security.TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update("""
                insert into cash_shift (id, tenant_id, branch_id, opened_by, opening_float, opened_at, created_at, updated_at)
                values (?, ?, ?, ?, 0, now(), now(), now())""", Uuids.v7(), owner.tenantId(), shop, owner.userId()));
        call(put(URL + "/" + shop + "/status").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(off), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TENANCY_BRANCH_IN_USE"))
                .andExpect(jsonPath("$.open[0]").value("open cash shifts: 1"));
        com.setupsworks.marunthagam.security.TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.update("delete from cash_shift where branch_id = ?", shop));

        call(put(URL + "/" + shop + "/status").header("If-Match", "\"0\"").contentType(MediaType.APPLICATION_JSON).content(off), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(2));
        call(get("/api/v1/stock-transfers/options"), owner).andExpect(jsonPath("$.toBranches[?(@.id == '%s')]".formatted(shop)).isEmpty());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> com.setupsworks.marunthagam.security.TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> transactions.execute(t -> series.next(shop, "SALES_INVOICE", Uuids.v7(), null))))
                .hasMessageContaining("switched off");
        call(put(URL + "/" + shop + "/status").header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content("{\"active\":true}"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
    }

    @Autowired
    com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade series;

    @Autowired
    org.springframework.transaction.support.TransactionTemplate transactions;

    @Test
    void aNewBranchStartsWithItsOwnNumbersAndKeepsWhatTheOwnerSetUp() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "branchnumbers", "branches-terms");
        Firms firms = seedFirms(owner);
        UUID fy = Uuids.v7();
        com.setupsworks.marunthagam.security.TenantContext.callAs(owner.tenantId(), owner.userId(), () -> {
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at,
                        updated_at) values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())""", fy,
                    owner.tenantId(), firms.main());
            // The head office already bills with its own series and has quotations switched off.
            for (String[] s : new String[][] { { "INV", "AM", "true" }, { "QT", "Q", "false" } }) {
                jdbc.update("""
                        insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, next_value,
                            is_active, created_at, updated_at) values (?, ?, ?, ?, ?, ?, 5, 7, ?, now(), now())""", Uuids.v7(),
                        owner.tenantId(), firms.head(), s[0], fy, s[1], Boolean.valueOf(s[2]));
            }
            return null;
        });
        UUID one = branchId(owner, firms.main(), "Shop one", "ONE");
        UUID two = branchId(owner, firms.main(), "Shop two", "TWO");
        org.assertj.core.api.Assertions.assertThat(prefix(owner, firms.head(), "INV")).isEqualTo("AM 7 true");
        org.assertj.core.api.Assertions.assertThat(prefix(owner, firms.head(), "QT")).isEqualTo("Q 7 false");
        org.assertj.core.api.Assertions.assertThat(prefix(owner, one, "INV")).isEqualTo("INV 1 true");
        org.assertj.core.api.Assertions.assertThat(prefix(owner, two, "INV")).isEqualTo("INV2 1 true");
        org.assertj.core.api.Assertions.assertThat(prefix(owner, two, "SUPPLIER_CLAIM")).startsWith("SC");
    }

    private UUID branchId(SignedUp owner, UUID firm, String name, String code) throws Exception {
        return UUID.fromString(JsonPath.read(postJson(owner, create(firm, name, code, null, null)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id"));
    }

    private String prefix(SignedUp owner, UUID branch, String type) {
        return com.setupsworks.marunthagam.security.TenantContext.callAs(owner.tenantId(), owner.userId(),
                () -> jdbc.queryForObject("select prefix || ' ' || next_value || ' ' || is_active from number_series where branch_id = ? and doc_type = ?",
                        String.class, branch, type));
    }

    @Test
    void branchRules() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "branchowner", "branches-terms");
        Firms firms = seedFirms(owner);
        String future = LocalDate.now().plusYears(2).toString();

        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(firms.head().toString()))
                .andExpect(jsonPath("$.items[0].headOffice").value(true))
                .andExpect(jsonPath("$.items[0].firmName").value("Test Medicals"))
                .andExpect(jsonPath("$.items[0].firmGstin").value("33AAJCN0778N1ZZ"))
                .andExpect(jsonPath("$.items[0].stateName").isNotEmpty())
                .andExpect(jsonPath("$.items[0].licences").isEmpty());
        call(get(URL + "/options"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.firms.length()").value(3))
                .andExpect(jsonPath("$.firms[?(@.id == '%s')].active".formatted(firms.off())).value(false))
                .andExpect(jsonPath("$.licenceKinds.length()").value(4))
                .andExpect(jsonPath("$.licenceKinds[?(@.kind == 'DRUG_RETAIL')].expiryRequired").value(true))
                .andExpect(jsonPath("$.licenceKinds[?(@.kind == 'FSSAI')].expiryRequired").value(false));

        // Add a branch to the Karnataka firm: it takes the firm's state, and it is not the head office.
        String res = postJson(owner, create(firms.karnataka(), "Bengaluru shop", "BLR", null, null)).andExpect(status().isCreated())
                .andExpect(header().string("ETag", "\"0\"")).andExpect(jsonPath("$.stateCode").value("29"))
                .andExpect(jsonPath("$.headOffice").value(false)).andExpect(jsonPath("$.firmName").value("Karnataka Distributors"))
                .andExpect(jsonPath("$.phone").doesNotExist()).andReturn().getResponse().getContentAsString();
        UUID blr = UUID.fromString(JsonPath.read(res, "$.id"));
        call(get(URL), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].headOffice").value(true))
                .andExpect(jsonPath("$.items[1].id").value(blr.toString()));
        call(get(URL + "?companyId=" + firms.karnataka()), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "?page=2147483647&size=200"), owner).andExpect(jsonPath("$.items").isEmpty());

        // Refusals: duplicate code, switched-off firm, unknown firm, bad formats (all fields at once).
        postJson(owner, create(firms.main(), "Another", "BLR", null, null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_BRANCH_CODE_TAKEN"));
        postJson(owner, create(firms.off(), "Off shop", "OFF", null, null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_FIRM_INACTIVE"));
        postJson(owner, create(Uuids.v7(), "Ghost", "GHO", null, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_FIRM_NOT_FOUND"));
        postJson(owner, create(firms.main(), "Lower", "low", null, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(owner, create(firms.main(), "Phone", "PH1", "12345", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
        postJson(owner, create(firms.main(), "Mail", "ML1", null, "not-an-email")).andExpect(status().isBadRequest());
        postJson(owner, "{\"companyId\":\"%s\",\"branch\":{\"name\":\"\",\"code\":\"\",\"pin\":\"1\"}}"
                .formatted(firms.main())).andExpect(status().isBadRequest());

        // Change: needs the version; contact stored as +91, e-mail lower-cased; an unchanged save keeps the version.
        putJson(owner, blr, null, branch("Bengaluru shop", "BLR", null, null)).andExpect(status().isPreconditionRequired());
        putJson(owner, blr, 0L, branch("Bengaluru main", "BLR", "9876543210", "Shop@Example.TEST")).andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.name").value("Bengaluru main"))
                .andExpect(jsonPath("$.phone").value("+919876543210")).andExpect(jsonPath("$.email").value("shop@example.test"))
                .andExpect(jsonPath("$.stateCode").value("29"));
        putJson(owner, blr, 0L, branch("Stale", "BLR", null, null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        putJson(owner, blr, 1L, branch("Bengaluru main", "BLR", "9876543210", "shop@example.test")).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        putJson(owner, blr, 1L, branch("Bengaluru main", "MAIN", null, null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANCY_BRANCH_CODE_TAKEN"));
        putJson(owner, blr, 1L, branch("Bengaluru main", "BLR2", null, null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("BLR2")).andExpect(jsonPath("$.phone").doesNotExist());

        // Licences: the branch's own set; drug licences need a future expiry, FSSAI is 14 digits, no kind twice.
        long v = 2;
        licences(owner, blr, v - 1, "[]").andExpect(status().isConflict()); // stale
        licences(owner, blr, v, licence("DRUG_RETAIL", "KA-R-1234", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_LICENCE_EXPIRY_REQUIRED"));
        licences(owner, blr, v, licence("DRUG_RETAIL", "KA-R-1234", "2020-01-01")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_LICENCE_EXPIRED"));
        licences(owner, blr, v, licence("FSSAI", "123", null)).andExpect(status().isBadRequest());
        licences(owner, blr, v, licence("FSSAI", "1234567890123X", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_FSSAI_INVALID"));
        licences(owner, blr, v, licence("FSSAI", "12345678901234", null) .replace("]", ",")
                + "{\"kind\":\"FSSAI\",\"number\":\"12345678901235\"}]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_LICENCE_DUPLICATE"));
        licences(owner, blr, v, "[{\"kind\":\"NOPE\",\"number\":\"12345\"}]").andExpect(status().isBadRequest());
        licences(owner, blr, v, "[{\"kind\":\"FSSAI\",\"number\":\"12345678901234\"},{\"kind\":\"DRUG_RETAIL\","
                + "\"number\":\"KA-R-1234\",\"validTo\":\"" + future + "\"}]").andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"3\"")).andExpect(jsonPath("$.licences.length()").value(2))
                .andExpect(jsonPath("$.licences[?(@.kind == 'DRUG_RETAIL')].validTo").value(future))
                .andExpect(jsonPath("$.licences[?(@.kind == 'FSSAI')].kindLabel").value("FSSAI licence"));
        call(get(URL + "?companyId=" + firms.karnataka()), owner).andExpect(jsonPath("$.items[0].licences.length()").value(2));
        // The same set again changes nothing; fewer kinds removes the rest.
        licences(owner, blr, 3, "[{\"kind\":\"FSSAI\",\"number\":\"12345678901234\"},{\"kind\":\"DRUG_RETAIL\","
                + "\"number\":\"KA-R-1234\",\"validTo\":\"" + future + "\"}]").andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(3));
        licences(owner, blr, 3, "[{\"kind\":\"FSSAI\",\"number\":\"12345678901234\"}]").andExpect(status().isOk())
                .andExpect(jsonPath("$.licences.length()").value(1)).andExpect(jsonPath("$.version").value(4));
        licences(owner, blr, 4, "[]").andExpect(status().isOk()).andExpect(jsonPath("$.licences").isEmpty());

        // Audit: who changed what, before / after.
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'BRANCH' and action = 'CREATE'")).isEqualTo(1);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'BRANCH' and action = 'UPDATE'")).isEqualTo(2);
        assertThat(count(owner, "select count(*) from audit_log where entity_type = 'LICENCE' and action = 'UPDATE'")).isEqualTo(3);

        // The database holds the same lines.
        licences(owner, blr, 5, "[{\"kind\":\"FSSAI\",\"number\":\"12345678901234\"}]").andExpect(status().isOk());
        assertDbRejects(owner, "insert into licence (id, tenant_id, company_id, branch_id, kind, number, created_at, updated_at) "
                + "select gen_random_uuid(), tenant_id, company_id, id, 'FSSAI', '12345678901299', now(), now() "
                + "from branch where id = ?", blr); // one licence of a kind per branch
        assertDbRejects(owner, "update branch set phone = '12345' where id = ?", blr);
        assertDbRejects(owner, "update branch set email = 'UPPER@CASE.TEST' where id = ?", blr);
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "brancha", "branches-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "branchb", "branches-terms");
        Firms firmsA = seedFirms(a);
        Firms firmsB = seedFirms(b);
        UUID branchA = UUID.fromString(JsonPath.read(postJson(a, create(firmsA.main(), "A shop", "ASH", null, null))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id"));

        // Another business sees none of it, can't change it, can't add to its firm, and may reuse the code.
        call(get(URL), b).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(firmsB.head().toString()));
        call(get(URL + "?companyId=" + firmsA.main()), b).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/options"), b).andExpect(jsonPath("$.firms[?(@.id == '%s')]".formatted(firmsA.main())).isEmpty());
        putJson(b, branchA, 0L, branch("Hacked", "ASH", null, null)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TENANCY_BRANCH_NOT_FOUND"));
        licences(b, branchA, 0, "[]").andExpect(status().isNotFound());
        postJson(b, create(firmsA.main(), "Into A", "INA", null, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANCY_FIRM_NOT_FOUND"));
        postJson(b, create(firmsB.main(), "B shop", "ASH", null, null)).andExpect(status().isCreated());
        call(get(URL), a).andExpect(jsonPath("$.totalItems").value(2));
        Long seen = TenantContext.callAs(b.tenantId(), b.userId(),
                () -> jdbc.queryForObject("select count(*) from branch where code = 'ASH'", Long.class));
        assertThat(seen).isEqualTo(1);
        // The database refuses a branch or licence pointing at another business's firm or branch.
        assertThatThrownBy(() -> TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, address_line1, pin, city, state_code, created_at,
                                    updated_at)
                values (?, ?, ?, 'X', 'XX', '1 Road', '600001', 'Chennai', '33', now(), now())""", Uuids.v7(), b.tenantId(),
                firmsA.main()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> TenantContext.callAs(b.tenantId(), b.userId(), () -> jdbc.update("""
                insert into licence (id, tenant_id, company_id, branch_id, kind, number, created_at, updated_at)
                values (?, ?, ?, ?, 'FSSAI', '12345678901234', now(), now())""", Uuids.v7(), b.tenantId(), firmsB.main(),
                branchA))).isInstanceOf(Exception.class);

        // A branch manager may look (PAGES.md "OW BM") but not change; a pharmacist has no access at all.
        String manager = staffBearer(a, "BRANCH_MANAGER");
        mvc.perform(get(URL).header("Authorization", manager)).andExpect(status().isOk());
        mvc.perform(get(URL + "/options").header("Authorization", manager)).andExpect(status().isOk());
        mvc.perform(post(URL).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                .content(create(firmsA.main(), "M", "MGR", null, null))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(put(URL + "/" + branchA).header("Authorization", manager).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content(branch("X", "ASH", null, null)))
                .andExpect(status().isForbidden());
        mvc.perform(put(URL + "/" + branchA + "/licences").header("Authorization", manager).header("If-Match", "\"0\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"licences\":[]}")).andExpect(status().isForbidden());
        String pharmacist = staffBearer(a, "PHARMACIST");
        mvc.perform(get(URL).header("Authorization", pharmacist)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL + "/options").header("Authorization", pharmacist)).andExpect(status().isForbidden());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    /** Main firm (Tamil Nadu) with its head office, a Karnataka firm and a switched-off firm, straight into the tables. */
    private Firms seedFirms(SignedUp who) {
        Firms firms = new Firms(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, is_primary, registration_type, gstin, legal_name, pan, address_line1,
                                         pin, city, state_code, created_at, updated_at)
                    values (?, ?, true, 'REGULAR', '33AAJCN0778N1ZZ', 'Test Medicals', 'AAJCN0778N', '1 Test Street',
                            '600001', 'Chennai', '33', now(), now())""", firms.main(), who.tenantId());
            jdbc.update("""
                    insert into company (id, tenant_id, is_primary, registration_type, gstin, legal_name, pan, address_line1,
                                         pin, city, state_code, edition, created_at, updated_at)
                    values (?, ?, false, 'REGULAR', '29AAJCN0778N1ZO', 'Karnataka Distributors', 'AAJCN0778N', '2 Test Road',
                            '560001', 'Bengaluru', '29', 'WHOLESALE', now(), now())""", firms.karnataka(), who.tenantId());
            jdbc.update("""
                    insert into company (id, tenant_id, is_primary, registration_type, legal_name, pan, address_line1, pin,
                                         city, state_code, active, created_at, updated_at)
                    values (?, ?, false, 'UNREGISTERED', 'Closed Trading', 'CCCPD5678D', '3 Test Lane', '600002', 'Chennai',
                            '33', false, now(), now())""", firms.off(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city,
                                        state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    firms.head(), who.tenantId(), firms.main());
            return null;
        });
        return firms;
    }

    private static String branch(String name, String code, String phone, String email) {
        return """
                {"name":"%s","code":"%s","addressLine1":"5 Test Road","pin":"560002","city":"Bengaluru"%s%s}"""
                .formatted(name, code, phone == null ? "" : ",\"phone\":\"" + phone + "\"",
                        email == null ? "" : ",\"email\":\"" + email + "\"");
    }

    private static String create(UUID companyId, String name, String code, String phone, String email) {
        return "{\"companyId\":\"%s\",\"branch\":%s}".formatted(companyId, branch(name, code, phone, email));
    }

    private static String licence(String kind, String number, String validTo) {
        return "[{\"kind\":\"%s\",\"number\":\"%s\"%s}]".formatted(kind, number,
                validTo == null ? "" : ",\"validTo\":\"" + validTo + "\"");
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private ResultActions postJson(SignedUp who, String json) throws Exception {
        return call(post(URL).contentType(MediaType.APPLICATION_JSON).content(json), who);
    }

    private ResultActions putJson(SignedUp who, UUID id, Long version, String json) throws Exception {
        MockHttpServletRequestBuilder req = put(URL + "/" + id).contentType(MediaType.APPLICATION_JSON).content(json);
        if (version != null) {
            req.header("If-Match", "\"" + version + "\"");
        }
        return call(req, who);
    }

    private ResultActions licences(SignedUp who, UUID id, long version, String listJson) throws Exception {
        return call(put(URL + "/" + id + "/licences").header("If-Match", "\"" + version + "\"")
                .contentType(MediaType.APPLICATION_JSON).content("{\"licences\":" + listJson + "}"), who);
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
