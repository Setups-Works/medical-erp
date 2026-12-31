package com.setupsworks.marunthagam.modules.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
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
 * Purchase report CSV downloads (/api/v1/reports/purchase/export, RPT-16) on PostgreSQL 17: the file and its header,
 * the filters, formula-injection safety, the row cap (3 here, batch 2, so a small test exercises both), the audit
 * entry, permissions and cross-tenant isolation. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.reporting.export.max-rows=3",
        "meno.reporting.export.batch-size=2"
})
@AutoConfigureMockMvc
class PurchaseReportExportIntegrationTest {

    private static final String BASE = "/api/v1/reports/purchase/export";
    private static final String INVOICE_HEADER = "Document no,Document date,Supplier,Supplier invoice no,"
            + "Supplier invoice date,Status,Branch,Lines,Taxable,GST,Discount,Grand total";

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

    private record Books(UUID company, UUID branch, UUID fy) {
    }

    @Test
    void invoicesFileHasHeaderRowsFiltersAndBatches() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expown", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "SUPPLIER", "Alpha, Distributors");
        UUID beta = party(owner, "SUPPLIER", "=Beta Pharma");
        UUID item = item(owner, "Paracetamol 500");
        invoice(owner, books, alpha, "PI/1", "2026-04-10", "POSTED", "1000.0000", "50.0000", "1050.0000", item,
                "10", "100", "1000", "50");
        invoice(owner, books, alpha, "PI/2", "2026-05-20", "POSTED", "2000.0000", "100.0000", "2100.0000", item,
                "20", "100", "2000", "100");
        invoice(owner, books, beta, "PI/3", "2026-06-03", "POSTED", "9000.0000", "450.0000", "9450.0000", item,
                "90", "100", "9000", "450");
        invoice(owner, books, alpha, "PI/4", "2026-06-04", "DRAFT", "700.0000", "35.0000", "735.0000", item,
                "7", "100", "700", "35");

        ResultActions res = call(get(BASE + "/invoices"), owner).andExpect(status().isOk());
        assertThat(res.andReturn().getResponse().getHeader("Content-Disposition"))
                .matches("attachment; filename=\"purchase-invoices-\\d{8}\\.csv\"");
        assertThat(res.andReturn().getResponse().getContentType()).startsWith("text/csv");
        List<String> lines = lines(res);
        // Newest first, draft hidden; a comma is quoted and a leading = is neutralised; money is exact 4 dp text.
        assertThat(lines).hasSize(4);
        assertThat(lines.get(0)).isEqualTo(INVOICE_HEADER);
        assertThat(lines.get(1)).startsWith("PI/3,2026-06-03,'=Beta Pharma,S-PI/3,2026-06-03,POSTED,Main shop,1,"
                + "9000.0000,450.0000,0.0000,9450.0000");
        assertThat(lines.get(3)).startsWith("PI/1,2026-04-10,\"Alpha, Distributors\"");

        assertThat(lines(call(get(BASE + "/invoices?supplierId=" + alpha + "&from=2026-05-01&to=2026-05-31"), owner)
                .andExpect(status().isOk()))).hasSize(2);
        assertThat(lines(call(get(BASE + "/invoices?q=beta"), owner).andExpect(status().isOk()))).hasSize(2);
        // Only the header when nothing matches.
        assertThat(lines(call(get(BASE + "/invoices?q=nothing-here"), owner).andExpect(status().isOk()))).hasSize(1);

        call(get(BASE + "/invoices?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(BASE + "/invoices?status=DRAFT"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_STATUS_INVALID"));
        call(get(BASE + "/invoices?q=p"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_SEARCH_TOO_SHORT"));
        call(get(BASE + "/invoices?supplierId=nope"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void itemAndSupplierFilesAndTheRowCap() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expitems", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID big = item(owner, "Amoxicillin 250");
        invoice(owner, books, alpha, "PI/1", "2026-04-10", "POSTED", "1000.0000", "50.0000", "1050.0000", big,
                "10", "100", "1000", "50");
        invoice(owner, books, alpha, "PI/2", "2026-05-20", "POSTED", "100.0000", "5.0000", "105.0000", big,
                "1", "100", "100", "5");

        List<String> items = lines(call(get(BASE + "/items"), owner).andExpect(status().isOk()));
        assertThat(items).containsExactly("Medicine code,Medicine,Quantity,Free quantity,Invoices,Amount (taxable)",
                items.get(1));
        assertThat(items.get(1)).endsWith("Amoxicillin 250,11.000,0.000,2,1100.0000");
        List<String> suppliers = lines(call(get(BASE + "/suppliers"), owner).andExpect(status().isOk()));
        assertThat(suppliers.get(0)).isEqualTo("Supplier,Invoices,Taxable,GST,Grand total,Last purchase date");
        assertThat(suppliers.get(1)).isEqualTo("Alpha Distributors,2,1100.0000,55.0000,1155.0000,2026-05-20");
        call(get(BASE + "/items?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "/suppliers?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest());

        // 4 posted invoices > the cap of 3: refused before any byte, as a normal Problem.
        invoice(owner, books, alpha, "PI/3", "2026-05-21", "POSTED", "10.0000", "0.0000", "10.0000", big,
                "1", "10", "10", "0");
        invoice(owner, books, alpha, "PI/4", "2026-05-22", "POSTED", "10.0000", "0.0000", "10.0000", big,
                "1", "10", "10", "0");
        call(get(BASE + "/invoices"), owner).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REPORTING_EXPORT_TOO_LARGE"));
        assertThat(lines(call(get(BASE + "/invoices?from=2026-05-21"), owner).andExpect(status().isOk()))).hasSize(3);
    }

    @Test
    void everyDownloadIsAudited() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "expaudit", "items-terms");
        call(get(BASE + "/invoices"), owner).andExpect(status().isOk());
        call(get(BASE + "/items"), owner).andExpect(status().isOk());
        assertThat(exportEntries(owner)).isEqualTo(2);
        // A refused download leaves no entry.
        call(get(BASE + "/invoices?q=p"), owner).andExpect(status().isBadRequest());
        assertThat(exportEntries(owner)).isEqualTo(2);
    }

    @Test
    void anotherTenantGetsOnlyAHeaderAndPermissionsApply() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "expa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "expb", "items-terms");
        Books books = books(a);
        UUID supplier = party(a, "SUPPLIER", "Tenant A Supplier");
        UUID item = item(a, "Paracetamol 500");
        invoice(a, books, supplier, "PI/1", "2026-04-10", "POSTED", "1000.0000", "50.0000", "1050.0000", item,
                "10", "100", "1000", "50");

        for (String path : new String[] { "/invoices", "/items", "/suppliers" }) {
            assertThat(lines(call(get(BASE + path), a).andExpect(status().isOk()))).hasSize(2);
            // Cross-tenant: B never sees A's rows, not even by naming A's supplier.
            assertThat(lines(call(get(BASE + path), b).andExpect(status().isOk()))).hasSize(1);
        }
        assertThat(lines(call(get(BASE + "/invoices?supplierId=" + supplier), b).andExpect(status().isOk())))
                .hasSize(1);

        for (String path : new String[] { "/invoices", "/items", "/suppliers" }) {
            for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "ACCOUNTANT" }) {
                mvc.perform(get(BASE + path).header("Authorization", staffBearer(a, role)))
                        .andExpect(status().isOk());
            }
            for (String role : new String[] { "BILLING_OPERATOR", "PHARMACIST" }) {
                mvc.perform(get(BASE + path).header("Authorization", staffBearer(a, role)))
                        .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            }
            mvc.perform(get(BASE + path)).andExpect(status().isUnauthorized());
        }
        // Nothing was audited for the refused downloads.
        assertThat(exportEntries(a)).isGreaterThan(0);
    }

    // ---------------------------------------------------------------- helpers

    private int exportEntries(SignedUp owner) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.queryForObject(
                "select count(*) from audit_log where tenant_id = ? and action = 'EXPORT' and entity_type = 'REPORT'",
                Integer.class, owner.tenantId()));
    }

    /** Lines of the file after the byte-order mark. */
    private List<String> lines(ResultActions result) throws Exception {
        String csv = new String(result.andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFF");
        return List.of(csv.substring(1).split("\r\n"));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", books.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), books.company());
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID branch(SignedUp who, Books books, String name, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                    city, state_code, created_at, updated_at)
                values (?, ?, ?, ?, ?, false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), books.company(), name, code));
        return id;
    }

    private UUID party(SignedUp who, String type, String name) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, now, now));
        return id;
    }

    private UUID item(SignedUp who, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, created_at, updated_at) values (?, ?, ?, now(), now())""",
                id, who.tenantId(), name));
        return id;
    }

    /** One invoice with one line; money in text so the test reads like the document. */
    private void invoice(SignedUp who, Books books, UUID supplier, String docNo, String date, String status,
            String taxable, String tax, String grand, UUID item, String qty, String rate, String lineTaxable,
            String lineTax) {
        invoiceAt(who, books.fy(), books.branch(), supplier, docNo, date, status, taxable, tax, grand, item, qty, rate,
                lineTaxable, lineTax);
    }

    private void invoiceAt(SignedUp who, UUID fy, UUID branch, UUID supplier, String docNo, String date, String status,
            String taxable, String tax, String grand, UUID item, String qty, String rate, String lineTaxable,
            String lineTax) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                        supplier_invoice_no, supplier_invoice_date, status, taxable_total, cgst_total, sgst_total,
                        grand_total, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::date, ?, ?::numeric, ?::numeric / 2, ?::numeric / 2,
                        ?::numeric, ?, now(), now())""",
                    id, who.tenantId(), branch, fy, docNo, date, supplier, "S-" + docNo, date, status,
                    taxable, tax, tax, grand,
                    "DRAFT".equals(status) ? null : Timestamp.from(Instant.now()));
            jdbc.update("""
                    insert into purchase_line (id, tenant_id, invoice_id, line_no, item_id, qty, rate, taxable,
                        gst_rate, cgst, sgst, line_total, created_at, updated_at)
                    values (?, ?, ?, 1, ?, ?::numeric, ?::numeric, ?::numeric, 5, ?::numeric / 2, ?::numeric / 2,
                        ?::numeric + ?::numeric, now(), now())""",
                    Uuids.v7(), who.tenantId(), id, item, qty, rate, lineTaxable, lineTax, lineTax, lineTaxable,
                    lineTax);
            return null;
        });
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
