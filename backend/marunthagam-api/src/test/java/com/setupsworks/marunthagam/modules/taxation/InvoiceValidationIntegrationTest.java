package com.setupsworks.marunthagam.modules.taxation;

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
 * Invoice validation (/gst/validation, GST-11) on PostgreSQL 17: a clean invoice, a wrong one, filters, the detail with
 * expected rates, the masters check, another tenant sees nothing, permissions. Invoices are inserted directly because
 * the Purchase invoice pages are separate. Synthetic data and made-up rates only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class InvoiceValidationIntegrationTest {

    private static final String BASE = "/api/v1/gst/validation";
    private static final String JUNE = "?from=2026-06-01&to=2026-06-30";
    /** Valid check characters; 33 = the test branch's state, 29 = another state. */
    private static final String SAME_STATE_GSTIN = "33AAAAA1111A1Z3";
    private static final String OTHER_STATE_GSTIN = "29BBBBB2222B1ZD";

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

    private record Books(UUID branch, UUID fy) {
    }

    @Test
    void checksInvoicesFiltersAndShowsOne() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ivalown", "items-terms");
        Books books = books(owner);
        rate(owner, "3004", "7.5");
        UUID local = party(owner, "Local Distributors", SAME_STATE_GSTIN, "33");
        UUID outside = party(owner, "Outside Pharma", OTHER_STATE_GSTIN, "29");
        UUID mapped = item(owner, "Test Syrup", "30049099");
        UUID noHsn = item(owner, "Test Tablet", null);

        UUID clean = invoice(owner, books, local, "PI/1", "2026-06-02", "POSTED", mapped,
                "1000", "37.50", "37.50", "0", "1075");
        // Another state but CGST + SGST charged.
        UUID wrong = invoice(owner, books, outside, "PI/2", "2026-06-03", "DRAFT", mapped,
                "1000", "37.50", "37.50", "0", "1075");
        invoice(owner, books, local, "PI/3", "2026-06-04", "POSTED", noHsn, "100", "3.75", "3.75", "0", "107.50");
        invoice(owner, books, local, "PI/4", "2026-06-05", "REVERSED", noHsn, "100", "3.75", "3.75", "0", "107.50");
        invoice(owner, books, local, "PI/5", "2026-05-20", "POSTED", noHsn, "100", "3.75", "3.75", "0", "107.50");

        // Drafts and posted in June; problems first, then newest.
        call(get(BASE + "/invoices" + JUNE), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.summary.checked").value(3))
                .andExpect(jsonPath("$.summary.withErrors").value(2))
                .andExpect(jsonPath("$.summary.clean").value(1))
                .andExpect(jsonPath("$.items[0].docNo").value("PI/3"))
                .andExpect(jsonPath("$.items[0].issues[0].code").value("HSN_MISSING"))
                .andExpect(jsonPath("$.items[1].docNo").value("PI/2"))
                .andExpect(jsonPath("$.items[1].supplyType").value("INTER_STATE"))
                .andExpect(jsonPath("$.items[1].issues[0].code").value("WRONG_TAX_TYPE"))
                .andExpect(jsonPath("$.items[1].issues[0].lineNo").value(1))
                .andExpect(jsonPath("$.items[2].docNo").value("PI/1"))
                .andExpect(jsonPath("$.items[2].errorCount").value(0))
                .andExpect(jsonPath("$.items[2].supplyType").value("INTRA_STATE"))
                .andExpect(jsonPath("$.items[2].taxTotal").value("75.0000"));

        call(get(BASE + "/invoices" + JUNE + "&outcome=clean"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.summary.checked").value(3))
                .andExpect(jsonPath("$.items[0].docNo").value("PI/1"));
        call(get(BASE + "/invoices" + JUNE + "&status=reversed"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].docNo").value("PI/4"));
        call(get(BASE + "/invoices" + JUNE + "&status=DRAFT"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/invoices" + JUNE + "&branchId=" + UUID.randomUUID()), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/invoices" + JUNE + "&size=1&page=1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.items[0].docNo").value("PI/2"));

        call(get(BASE + "/invoices/" + wrong), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoice.docNo").value("PI/2"))
                .andExpect(jsonPath("$.lines[0].hsn").value("30049099"))
                .andExpect(jsonPath("$.lines[0].gstRate").value("7.50"))
                .andExpect(jsonPath("$.lines[0].expectedRate").value("7.50"))
                .andExpect(jsonPath("$.lines[0].rateHsn").value("3004"))
                .andExpect(jsonPath("$.cgstTotal").value("37.5000"));
        call(get(BASE + "/invoices/" + clean), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoice.issues.length()").value(0));
        call(get(BASE + "/invoices/" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAX_VALIDATION_INVOICE_NOT_FOUND"));

        call(get(BASE + "/invoices?from=2026-06-30&to=2026-06-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_VALIDATION_RANGE_INVALID"));
        call(get(BASE + "/invoices?from=2025-01-01&to=2026-06-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_VALIDATION_RANGE_INVALID"));
        call(get(BASE + "/invoices" + JUNE + "&status=OPEN"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_VALIDATION_STATUS_INVALID"));
        call(get(BASE + "/invoices" + JUNE + "&outcome=bad"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_VALIDATION_OUTCOME_INVALID"));
        call(get(BASE + "/invoices?from=2026-06-01"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "/invoices" + JUNE + "&size=201"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void mastersCheckFindsMissingHsnUnratedHsnAndBadGstins() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "ivalmast", "items-terms");
        rate(owner, "3004", "7.5");
        item(owner, "Rated Syrup", "30049099");
        item(owner, "Unrated Cream", "3401");
        item(owner, "Unrated Gel", "3401");
        item(owner, "No Hsn Tablet", null);
        party(owner, "Good Supplier", SAME_STATE_GSTIN, "33");
        party(owner, "Wrong State Supplier", OTHER_STATE_GSTIN, "33");
        party(owner, "Bad Check Supplier", "33AAAAA1111A1Z4", "33");

        call(get(BASE + "/masters"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.itemsWithoutHsnCount").value(1))
                .andExpect(jsonPath("$.itemsWithoutHsn[0].name").value("No Hsn Tablet"))
                .andExpect(jsonPath("$.unratedHsns.length()").value(1))
                .andExpect(jsonPath("$.unratedHsns[0].hsn").value("3401"))
                .andExpect(jsonPath("$.unratedHsns[0].itemCount").value(2))
                .andExpect(jsonPath("$.partyIssues.length()").value(2))
                .andExpect(jsonPath("$.partyIssues[0].name").value("Bad Check Supplier"))
                .andExpect(jsonPath("$.partyIssues[0].issue").value("GSTIN_INVALID"))
                .andExpect(jsonPath("$.partyIssues[1].issue").value("STATE_MISMATCH"));
    }

    @Test
    void anotherTenantSeesNothingAndPermissionsApply() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "ivala", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "ivalb", "items-terms");
        Books books = books(a);
        UUID supplier = party(a, "Tenant A Supplier", "33CCCCC3333C1Z9", "29");
        UUID item = item(a, "Tenant A Medicine", null);
        UUID inv = invoice(a, books, supplier, "PI/1", "2026-06-02", "POSTED", item, "100", "3.75", "3.75", "0",
                "107.50");

        // Cross-tenant: B never sees A's invoice or masters; asking for A's invoice by id is a 404.
        call(get(BASE + "/invoices" + JUNE), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.summary.checked").value(0));
        call(get(BASE + "/invoices/" + inv), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAX_VALIDATION_INVOICE_NOT_FOUND"));
        call(get(BASE + "/masters"), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.itemsWithoutHsnCount").value(0))
                .andExpect(jsonPath("$.partyIssues.length()").value(0));
        call(get(BASE + "/invoices" + JUNE), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "/masters"), a).andExpect(status().isOk()).andExpect(jsonPath("$.partyIssues.length()").value(1));

        String accountant = staffBearer(a, "ACCOUNTANT");
        for (String path : new String[] { BASE + "/invoices" + JUNE, BASE + "/invoices/" + inv, BASE + "/masters" }) {
            mvc.perform(get(path).header("Authorization", accountant)).andExpect(status().isOk());
            for (String role : new String[] { "BRANCH_MANAGER", "BILLING_OPERATOR", "PHARMACIST" }) {
                mvc.perform(get(path).header("Authorization", staffBearer(a, role))).andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            }
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private void rate(SignedUp who, String hsn, String percent) throws Exception {
        String res = call(post("/api/v1/tax-rates").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rate\":\"%s\",\"validFrom\":\"2026-04-01\"}".formatted(percent)), who)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String rateId = JsonPath.read(res, "$.id");
        call(post("/api/v1/hsn-rates").contentType(MediaType.APPLICATION_JSON)
                .content("{\"hsn\":\"%s\",\"taxRateId\":\"%s\",\"validFrom\":\"2026-04-01\"}".formatted(hsn, rateId)),
                who).andExpect(status().isCreated());
    }

    private Books books(SignedUp who) {
        UUID company = Uuids.v7();
        Books books = new Books(Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), company);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""",
                    books.fy(), who.tenantId(), company);
            return null;
        });
        return books;
    }

    private UUID party(SignedUp who, String name, String gstin, String state) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, gstin, state_code, is_active, created_at, updated_at)
                values (?, ?, 'SUPPLIER', ?, ?, ?, true, ?, ?)""", id, who.tenantId(), name, gstin, state, now, now));
        return id;
    }

    private UUID item(SignedUp who, String name, String hsn) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, hsn_code, created_at, updated_at)
                values (?, ?, ?, ?, now(), now())""", id, who.tenantId(), name, hsn));
        return id;
    }

    /** One invoice with one line at 7.5%; money in text so the test reads like the document. */
    private UUID invoice(SignedUp who, Books books, UUID supplier, String docNo, String date, String status, UUID item,
            String taxable, String cgst, String sgst, String igst, String grand) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                        supplier_invoice_no, supplier_invoice_date, status, taxable_total, cgst_total, sgst_total,
                        igst_total, grand_total, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::date, ?, ?::numeric, ?::numeric, ?::numeric, ?::numeric,
                        ?::numeric, ?, now(), now())""",
                    id, who.tenantId(), books.branch(), books.fy(), docNo, date, supplier, "S-" + docNo, date, status,
                    taxable, cgst, sgst, igst, grand, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now()));
            jdbc.update("""
                    insert into purchase_line (id, tenant_id, invoice_id, line_no, item_id, qty, rate, taxable,
                        gst_rate, cgst, sgst, igst, line_total, created_at, updated_at)
                    values (?, ?, ?, 1, ?, 1, ?::numeric, ?::numeric, 7.5, ?::numeric, ?::numeric, ?::numeric,
                        ?::numeric, now(), now())""",
                    Uuids.v7(), who.tenantId(), id, item, taxable, taxable, cgst, sgst, igst, grand);
            return null;
        });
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
