package com.setupsworks.marunthagam.modules.reporting;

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
 * Purchase history report (/reports/purchase, RPT-03) on PostgreSQL 17: all suppliers, totals over the whole
 * filtered set (posted only, reversed listed, drafts hidden), filters, paging, item-wise view, another tenant sees
 * nothing, permissions. Invoices are inserted directly because the Purchase invoice pages are separate. Synthetic
 * data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class PurchaseReportIntegrationTest {

    private static final String BASE = "/api/v1/reports/purchase";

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
    void invoicesAcrossSuppliersWithTotalsFiltersAndPaging() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "prepown", "items-terms");
        Books books = books(owner);
        UUID branch2 = branch(owner, books, "Second shop", "SEC");
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma");
        UUID item = item(owner, "Paracetamol 500");
        invoice(owner, books, alpha, "PI/1", "2026-04-10", "POSTED", "1000.0000", "50.0000", "1050.0000", item,
                "10", "100", "1000", "50");
        invoice(owner, books, alpha, "PI/2", "2026-05-20", "POSTED", "2000.0000", "100.0000", "2100.0000", item,
                "20", "100", "2000", "100");
        invoice(owner, books, alpha, "PI/3", "2026-06-01", "REVERSED", "500.0000", "25.0000", "525.0000", item,
                "5", "100", "500", "25");
        invoice(owner, books, alpha, "PI/4", "2026-06-02", "DRAFT", "700.0000", "35.0000", "735.0000", item,
                "7", "100", "700", "35");
        invoice(owner, books, beta, "PI/5", "2026-06-03", "POSTED", "9000.0000", "450.0000", "9450.0000", item,
                "90", "100", "9000", "450");
        invoiceAt(owner, books.fy(), branch2, beta, "PI/6", "2026-06-04", "POSTED", "100.0000", "5.0000", "105.0000",
                item, "1", "100", "100", "5");

        // Everything posted or reversed; drafts hidden; reversed listed but not in the totals; newest first.
        call(get(BASE), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(5))
                .andExpect(jsonPath("$.totals.invoiceCount").value(4))
                .andExpect(jsonPath("$.totals.taxable").value("12100.0000"))
                .andExpect(jsonPath("$.totals.tax").value("605.0000"))
                .andExpect(jsonPath("$.totals.discount").value("0.0000"))
                .andExpect(jsonPath("$.totals.grandTotal").value("12705.0000"))
                .andExpect(jsonPath("$.items[0].docNo").value("PI/6"))
                .andExpect(jsonPath("$.items[0].supplierName").value("Beta Pharma"))
                .andExpect(jsonPath("$.items[0].branchName").value("Second shop"))
                .andExpect(jsonPath("$.items[1].docNo").value("PI/5"))
                .andExpect(jsonPath("$.items[2].docNo").value("PI/3"))
                .andExpect(jsonPath("$.items[2].status").value("REVERSED"))
                .andExpect(jsonPath("$.items[3].lineCount").value(1))
                .andExpect(jsonPath("$.items[3].grandTotal").value("2100.0000"));

        // Totals cover the whole filtered set, not just the page.
        call(get(BASE + "?size=1&page=1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].docNo").value("PI/5"))
                .andExpect(jsonPath("$.totalPages").value(5)).andExpect(jsonPath("$.totals.invoiceCount").value(4))
                .andExpect(jsonPath("$.totals.grandTotal").value("12705.0000"));
        call(get(BASE + "?page=9"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));

        call(get(BASE + "?supplierId=" + alpha), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.totals.invoiceCount").value(2))
                .andExpect(jsonPath("$.totals.grandTotal").value("3150.0000"));
        call(get(BASE + "?branchId=" + branch2), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].docNo").value("PI/6"));
        call(get(BASE + "?from=2026-05-01&to=2026-05-31"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].docNo").value("PI/2"));
        call(get(BASE + "?status=reversed"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].docNo").value("PI/3"))
                .andExpect(jsonPath("$.totals.invoiceCount").value(0))
                .andExpect(jsonPath("$.totals.grandTotal").value("0.0000"));
        call(get(BASE + "?status=POSTED"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(4));

        // q: document no, supplier's invoice no (S-<docNo> in the helper) and supplier name; case-insensitive.
        call(get(BASE + "?q=pi/2"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=S-PI/5"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE + "?q=beta"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "?q=100%25"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "?q=p"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_SEARCH_TOO_SHORT"));

        call(get(BASE + "?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(BASE + "?status=DRAFT"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_STATUS_INVALID"));
        call(get(BASE + "?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?from=not-a-date"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?supplierId=nope"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void emptyReportIsZeroNotAnError() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "prepempty", "items-terms");
        call(get(BASE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totals.invoiceCount").value(0))
                .andExpect(jsonPath("$.totals.grandTotal").value("0.0000")).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
        call(get(BASE + "/items"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void itemWiseAcrossSuppliersFromPostedInvoicesOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "prepitems", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma");
        UUID big = item(owner, "Amoxicillin 250");
        UUID small = item(owner, "Cetirizine 10");
        invoice(owner, books, alpha, "PI/1", "2026-04-10", "POSTED", "1000.0000", "50.0000", "1050.0000", big,
                "10", "100", "1000", "50");
        invoice(owner, books, beta, "PI/2", "2026-05-20", "POSTED", "300.0000", "15.0000", "315.0000", big,
                "3", "100", "300", "15");
        invoice(owner, books, alpha, "PI/3", "2026-05-21", "POSTED", "50.0000", "2.5000", "52.5000", small,
                "5", "10", "50", "2.5");
        invoice(owner, books, alpha, "PI/4", "2026-06-01", "REVERSED", "9999.0000", "0.0000", "9999.0000", small,
                "9", "100", "9999", "0");
        invoice(owner, books, alpha, "PI/5", "2026-06-02", "DRAFT", "8888.0000", "0.0000", "8888.0000", small,
                "8", "100", "8888", "0");

        call(get(BASE + "/items"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.items[0].qty").value("13.000"))
                .andExpect(jsonPath("$.items[0].freeQty").value("0.000"))
                .andExpect(jsonPath("$.items[0].invoiceCount").value(2))
                .andExpect(jsonPath("$.items[0].amount").value("1300.0000"))
                .andExpect(jsonPath("$.items[1].itemName").value("Cetirizine 10"))
                .andExpect(jsonPath("$.items[1].amount").value("50.0000"));
        call(get(BASE + "/items?supplierId=" + beta), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].qty").value("3.000"));
        call(get(BASE + "/items?from=2026-05-01&to=2026-05-31"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].qty").value("3.000")).andExpect(jsonPath("$.totalItems").value(2));
        call(get(BASE + "/items?size=1&page=1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].itemName").value("Cetirizine 10"));
        call(get(BASE + "/items?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(BASE + "/items?size=201"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void supplierWiseFromPostedInvoicesOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "prepsupp", "items-terms");
        Books books = books(owner);
        UUID alpha = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID beta = party(owner, "SUPPLIER", "Beta Pharma");
        UUID item = item(owner, "Amoxicillin 250");
        invoice(owner, books, alpha, "PI/1", "2026-04-10", "POSTED", "1000.0000", "50.0000", "1050.0000", item,
                "10", "100", "1000", "50");
        invoice(owner, books, alpha, "PI/2", "2026-05-20", "POSTED", "100.0000", "5.0000", "105.0000", item,
                "1", "100", "100", "5");
        invoice(owner, books, beta, "PI/3", "2026-05-21", "POSTED", "300.0000", "15.0000", "315.0000", item,
                "3", "100", "300", "15");
        invoice(owner, books, beta, "PI/4", "2026-06-01", "REVERSED", "9999.0000", "0.0000", "9999.0000", item,
                "9", "100", "9999", "0");
        invoice(owner, books, beta, "PI/5", "2026-06-02", "DRAFT", "8888.0000", "0.0000", "8888.0000", item,
                "8", "100", "8888", "0");

        call(get(BASE + "/suppliers"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].supplierName").value("Alpha Distributors"))
                .andExpect(jsonPath("$.items[0].invoiceCount").value(2))
                .andExpect(jsonPath("$.items[0].taxable").value("1100.0000"))
                .andExpect(jsonPath("$.items[0].tax").value("55.0000"))
                .andExpect(jsonPath("$.items[0].grandTotal").value("1155.0000"))
                .andExpect(jsonPath("$.items[0].lastPurchaseDate").value("2026-05-20"))
                .andExpect(jsonPath("$.items[1].supplierName").value("Beta Pharma"))
                .andExpect(jsonPath("$.items[1].grandTotal").value("315.0000"));
        call(get(BASE + "/suppliers?from=2026-05-21&to=2026-05-31"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].supplierName").value("Beta Pharma"));
        call(get(BASE + "/suppliers?size=1&page=1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].supplierName").value("Beta Pharma"));
        call(get(BASE + "/suppliers?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(BASE + "/suppliers?size=201"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void anotherTenantSeesNothingAndPermissionsApply() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "prepa", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "prepb", "items-terms");
        Books books = books(a);
        UUID supplier = party(a, "SUPPLIER", "Tenant A Supplier");
        UUID item = item(a, "Paracetamol 500");
        invoice(a, books, supplier, "PI/1", "2026-04-10", "POSTED", "1000.0000", "50.0000", "1050.0000", item,
                "10", "100", "1000", "50");

        // Cross-tenant: B asking for A's supplier by id gets an empty report, never A's rows.
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totals.invoiceCount").value(0));
        call(get(BASE + "?supplierId=" + supplier), b).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.totals.grandTotal").value("0.0000"));
        call(get(BASE + "?q=Tenant"), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/items"), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/suppliers"), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(BASE + "/suppliers"), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BASE), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));

        for (String path : new String[] { BASE, BASE + "/items", BASE + "/suppliers" }) {
            for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "ACCOUNTANT" }) {
                mvc.perform(get(path).header("Authorization", staffBearer(a, role))).andExpect(status().isOk());
            }
            for (String role : new String[] { "BILLING_OPERATOR", "PHARMACIST" }) {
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
