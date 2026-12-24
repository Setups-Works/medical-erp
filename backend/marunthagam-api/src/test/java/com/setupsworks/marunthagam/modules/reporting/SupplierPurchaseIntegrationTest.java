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
 * Supplier purchase register (/masters/suppliers/[id]/purchases, RPT-03) on PostgreSQL 17: invoice list with totals
 * (posted only, reversed listed, drafts hidden), date and status filters, paging, item-wise view, 404 for unknown /
 * customer / another tenant's supplier, permissions. Invoices are inserted directly because the Purchase invoice
 * pages are separate. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SupplierPurchaseIntegrationTest {

    private static final String BASE = "/api/v1/reports/purchase/suppliers/";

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
    void invoicesWithTotalsFiltersAndPaging() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "purcown", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID other = party(owner, "SUPPLIER", "Beta Pharma");
        UUID item = item(owner, "Paracetamol 500");
        invoice(owner, books, supplier, "PI/1", "2026-04-10", "POSTED", "1000.0000", "50.0000", "1050.0000", item,
                "10", "100", "1000", "50");
        invoice(owner, books, supplier, "PI/2", "2026-05-20", "POSTED", "2000.0000", "100.0000", "2100.0000", item,
                "20", "100", "2000", "100");
        invoice(owner, books, supplier, "PI/3", "2026-06-01", "REVERSED", "500.0000", "25.0000", "525.0000", item,
                "5", "100", "500", "25");
        invoice(owner, books, supplier, "PI/4", "2026-06-02", "DRAFT", "700.0000", "35.0000", "735.0000", item,
                "7", "100", "700", "35");
        invoice(owner, books, other, "PI/5", "2026-06-03", "POSTED", "9000.0000", "450.0000", "9450.0000", item,
                "90", "100", "9000", "450");

        // Posted only in the totals; reversed listed; draft and the other supplier's invoice absent. Newest first.
        call(get(BASE + supplier + "/invoices"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.supplier.name").value("Alpha Distributors"))
                .andExpect(jsonPath("$.summary.invoiceCount").value(2))
                .andExpect(jsonPath("$.summary.taxable").value("3000.0000"))
                .andExpect(jsonPath("$.summary.tax").value("150.0000"))
                .andExpect(jsonPath("$.summary.grandTotal").value("3150.0000"))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].docNo").value("PI/3"))
                .andExpect(jsonPath("$.items[0].status").value("REVERSED"))
                .andExpect(jsonPath("$.items[1].docNo").value("PI/2"))
                .andExpect(jsonPath("$.items[1].lineCount").value(1))
                .andExpect(jsonPath("$.items[1].branchName").value("Main shop"))
                .andExpect(jsonPath("$.items[2].docNo").value("PI/1"));

        call(get(BASE + supplier + "/invoices?from=2026-05-01&to=2026-05-31"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.summary.invoiceCount").value(1))
                .andExpect(jsonPath("$.items[0].docNo").value("PI/2"));
        call(get(BASE + supplier + "/invoices?status=reversed"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].docNo").value("PI/3"));
        call(get(BASE + supplier + "/invoices?size=2&page=1"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));
        call(get(BASE + supplier + "/invoices?page=9"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        call(get(BASE + supplier + "/invoices?from=2026-06-01&to=2026-05-01"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(BASE + supplier + "/invoices?status=DRAFT"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_STATUS_INVALID"));
        call(get(BASE + supplier + "/invoices?size=0"), owner).andExpect(status().isBadRequest());
        call(get(BASE + supplier + "/invoices?from=not-a-date"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void emptyHistoryIsZeroNotAnError() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "purcempty", "items-terms");
        UUID supplier = party(owner, "SUPPLIER", "Quiet Supplier");
        call(get(BASE + supplier + "/invoices"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.invoiceCount").value(0))
                .andExpect(jsonPath("$.summary.grandTotal").value("0.0000")).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + supplier + "/items"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void itemWiseFromPostedInvoicesOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "purcitems", "items-terms");
        Books books = books(owner);
        UUID supplier = party(owner, "SUPPLIER", "Alpha Distributors");
        UUID big = item(owner, "Amoxicillin 250");
        UUID small = item(owner, "Cetirizine 10");
        invoice(owner, books, supplier, "PI/1", "2026-04-10", "POSTED", "1000.0000", "50.0000", "1050.0000", big,
                "10", "100", "1000", "50");
        invoice(owner, books, supplier, "PI/2", "2026-05-20", "POSTED", "300.0000", "15.0000", "315.0000", big,
                "3", "100", "300", "15");
        invoice(owner, books, supplier, "PI/3", "2026-05-21", "POSTED", "50.0000", "2.5000", "52.5000", small,
                "5", "10", "50", "2.5");
        invoice(owner, books, supplier, "PI/4", "2026-06-01", "REVERSED", "9999.0000", "0.0000", "9999.0000", small,
                "9", "100", "9999", "0");

        call(get(BASE + supplier + "/items"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.items[0].qty").value("13.000"))
                .andExpect(jsonPath("$.items[0].invoiceCount").value(2))
                .andExpect(jsonPath("$.items[0].taxable").value("1300.0000"))
                .andExpect(jsonPath("$.items[0].lastPurchaseDate").value("2026-05-20"))
                .andExpect(jsonPath("$.items[1].itemName").value("Cetirizine 10"))
                .andExpect(jsonPath("$.items[1].taxable").value("50.0000"));
        call(get(BASE + supplier + "/items?from=2026-05-01&to=2026-05-31"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].qty").value("3.000"));
    }

    @Test
    void notFoundCasesAndPermissionsAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "purca", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "purcb", "items-terms");
        Books books = books(a);
        UUID supplier = party(a, "SUPPLIER", "Tenant A Supplier");
        UUID customer = party(a, "CUSTOMER", "Synthetic Customer");
        UUID item = item(a, "Paracetamol 500");
        invoice(a, books, supplier, "PI/1", "2026-04-10", "POSTED", "1000.0000", "50.0000", "1050.0000", item,
                "10", "100", "1000", "50");

        for (UUID id : new UUID[] { UUID.randomUUID(), customer }) {
            call(get(BASE + id + "/invoices"), a).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
            call(get(BASE + id + "/items"), a).andExpect(status().isNotFound());
        }
        // Cross-tenant: tenant B gets the same 404 and never sees tenant A's invoices.
        call(get(BASE + supplier + "/invoices"), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARTY_SUPPLIER_NOT_FOUND"));
        call(get(BASE + supplier + "/items"), b).andExpect(status().isNotFound());
        call(get(BASE + "not-a-uuid/invoices"), a).andExpect(status().isBadRequest());

        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER", "ACCOUNTANT" }) {
            mvc.perform(get(BASE + supplier + "/invoices").header("Authorization", staffBearer(a, role)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.summary.invoiceCount").value(1));
        }
        for (String role : new String[] { "BILLING_OPERATOR", "PHARMACIST" }) {
            mvc.perform(get(BASE + supplier + "/invoices").header("Authorization", staffBearer(a, role)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(BASE + supplier + "/invoices")).andExpect(status().isUnauthorized());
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
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                        supplier_invoice_no, supplier_invoice_date, status, taxable_total, cgst_total, sgst_total,
                        grand_total, posted_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?::date, ?, ?, ?::date, ?, ?::numeric, ?::numeric / 2, ?::numeric / 2,
                        ?::numeric, ?, now(), now())""",
                    id, who.tenantId(), books.branch(), books.fy(), docNo, date, supplier, "S-" + docNo, date, status,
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
