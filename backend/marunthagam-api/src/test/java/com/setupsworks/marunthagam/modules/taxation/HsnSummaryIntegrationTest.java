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
 * HSN summary (/gst/hsn-summary, GST-02) on PostgreSQL 17: only posted invoices count, grouping by HSN / unit / rate,
 * the no-HSN row, company and branch filters, validation errors, another tenant sees nothing, permissions. Sales
 * invoices are inserted directly because billing is not built. Synthetic data and made-up rates only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms",
        "meno.taxation.hsn-summary.max-days=100"
})
@AutoConfigureMockMvc
class HsnSummaryIntegrationTest {

    private static final String BASE = "/api/v1/gst/hsn-summary";
    private static final String JUNE = "?from=2026-06-01&to=2026-06-30";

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
    void sumsOnlyPostedInvoicesAndGroupsByHsnUnitAndRate() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "hsnown", "items-terms");
        Books books = books(owner, "MAIN");
        UUID strip = unit(owner, "STRIP");
        UUID syrupA = item(owner, "Test Syrup A", "30049099", strip);
        UUID syrupB = item(owner, "Test Syrup B", "30049099", strip);
        UUID noHsn = item(owner, "Test Tablet", null, null);

        UUID inv1 = invoice(owner, books, "INV/1", "2026-06-02", "POSTED");
        line(owner, books, inv1, 1, syrupA, "10", "1", "5", "100", "2.50", "2.50", "0", "105");
        line(owner, books, inv1, 2, syrupB, "4", "0", "5", "50", "1.25", "1.25", "0", "52.50");
        line(owner, books, inv1, 3, syrupA, "2", "0", "12", "20", "1.20", "1.20", "0", "22.40");
        line(owner, books, inv1, 4, noHsn, "3", "0", "5", "30", "0.75", "0.75", "0", "31.50");
        UUID inv2 = invoice(owner, books, "INV/2", "2026-06-30", "POSTED");
        line(owner, books, inv2, 1, syrupA, "1", "0", "5", "10", "0", "0", "0.50", "10.50");
        // Draft, cancelled and out-of-range invoices must not count.
        line(owner, books, invoice(owner, books, "INV/3", "2026-06-03", "DRAFT"), 1, syrupA, "9", "0", "5", "900", "0", "0", "0", "900");
        line(owner, books, invoice(owner, books, "INV/4", "2026-06-04", "CANCELLED"), 1, syrupA, "9", "0", "5", "900", "0", "0", "0", "900");
        line(owner, books, invoice(owner, books, "INV/5", "2026-07-01", "POSTED"), 1, syrupA, "9", "0", "5", "900", "0", "0", "0", "900");

        call(get(BASE + JUNE), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].hsn").value("30049099"))
                .andExpect(jsonPath("$.items[0].rate").value("5.00"))
                .andExpect(jsonPath("$.items[0].unitCode").value("STRIP"))
                .andExpect(jsonPath("$.items[0].description").value("2 medicines"))
                .andExpect(jsonPath("$.items[0].lineCount").value(3))
                .andExpect(jsonPath("$.items[0].totalQty").value("16.0000"))
                .andExpect(jsonPath("$.items[0].taxable").value("160.0000"))
                .andExpect(jsonPath("$.items[0].cgst").value("3.7500"))
                .andExpect(jsonPath("$.items[0].sgst").value("3.7500"))
                .andExpect(jsonPath("$.items[0].igst").value("0.5000"))
                .andExpect(jsonPath("$.items[0].cess").value("0.0000"))
                .andExpect(jsonPath("$.items[0].totalValue").value("168.0000"))
                .andExpect(jsonPath("$.items[0].missing").value(false))
                .andExpect(jsonPath("$.items[1].rate").value("12.00"))
                .andExpect(jsonPath("$.items[1].description").value("Test Syrup A"))
                .andExpect(jsonPath("$.items[2].missing").value(true))
                .andExpect(jsonPath("$.items[2].hsn").doesNotExist())
                .andExpect(jsonPath("$.items[2].unitCode").doesNotExist())
                .andExpect(jsonPath("$.totals.invoiceCount").value(2))
                .andExpect(jsonPath("$.totals.lineCount").value(5))
                .andExpect(jsonPath("$.totals.missingHsnLines").value(1))
                .andExpect(jsonPath("$.totals.taxable").value("210.0000"))
                .andExpect(jsonPath("$.totals.totalTax").value("11.9000"))
                .andExpect(jsonPath("$.totals.totalValue").value("221.9000"));

        // Filters: the right company / branch keep the rows, another company or branch is a 404.
        call(get(BASE + JUNE + "&companyId=" + books.company() + "&branchId=" + books.branch()), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.totals.invoiceCount").value(2));
        call(get(BASE + "?from=2026-07-01&to=2026-07-31"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totals.invoiceCount").value(1));
        call(get(BASE + "?from=2026-08-01&to=2026-08-31"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totals.totalValue").value("0.0000"))
                .andExpect(jsonPath("$.totals.invoiceCount").value(0));
        call(get(BASE + JUNE + "&companyId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAX_HSN_SUMMARY_COMPANY_NOT_FOUND"));
        call(get(BASE + JUNE + "&branchId=" + UUID.randomUUID()), owner).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAX_HSN_SUMMARY_BRANCH_NOT_FOUND"));

        // Options: companies, branches, the configured window.
        call(get(BASE + "/options"), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.maxDays").value(100))
                .andExpect(jsonPath("$.companies.length()").value(1))
                .andExpect(jsonPath("$.companies[0].id").value(books.company().toString()))
                .andExpect(jsonPath("$.branches[0].id").value(books.branch().toString()))
                .andExpect(jsonPath("$.branches[0].companyId").value(books.company().toString()));
    }

    @Test
    void branchFilterNarrowsToOneBranch() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "hsnbranch", "items-terms");
        Books main = books(owner, "MAIN");
        UUID second = branch(owner, main.company(), "SECOND");
        UUID syrup = item(owner, "Test Syrup", "30049099", null);
        UUID a = invoice(owner, main, "INV/1", "2026-06-02", "POSTED");
        line(owner, main, a, 1, syrup, "1", "0", "5", "10", "0.25", "0.25", "0", "10.50");
        UUID b = invoice(owner, new Books(main.company(), second, main.fy()), "INV/2", "2026-06-02", "POSTED");
        line(owner, new Books(main.company(), second, main.fy()), b, 1, syrup, "2", "0", "5", "20", "0.50", "0.50", "0", "21");

        call(get(BASE + JUNE), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totals.invoiceCount").value(2))
                .andExpect(jsonPath("$.totals.taxable").value("30.0000"));
        call(get(BASE + JUNE + "&branchId=" + second), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.invoiceCount").value(1)).andExpect(jsonPath("$.totals.taxable").value("20.0000"));
    }

    @Test
    void validatesTheRange() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "hsnrange", "items-terms");
        call(get(BASE + "?from=2026-06-30&to=2026-06-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_HSN_SUMMARY_RANGE_INVALID"));
        // 101 days with a cap of 100; exactly 100 is fine.
        call(get(BASE + "?from=2026-01-01&to=2026-04-11"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TAX_HSN_SUMMARY_WINDOW_TOO_LONG"));
        call(get(BASE + "?from=2026-01-01&to=2026-04-10"), owner).andExpect(status().isOk());
        call(get(BASE + "?from=2026-06-01"), owner).andExpect(status().isBadRequest());
        call(get(BASE + "?from=nope&to=2026-06-01"), owner).andExpect(status().isBadRequest());
        call(get(BASE + JUNE + "&companyId=not-a-uuid"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void anotherTenantSeesNothingAndPermissionsApply() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "hsna", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "hsnb", "items-terms");
        Books books = books(a, "MAIN");
        UUID item = item(a, "Tenant A Medicine", "30049099", null);
        line(a, books, invoice(a, books, "INV/1", "2026-06-02", "POSTED"), 1, item, "1", "0", "5", "10", "0.25",
                "0.25", "0", "10.50");

        // B never sees A's sales; naming A's company or branch is a 404 (never a 403, never a leak).
        call(get(BASE + JUNE), b).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totals.invoiceCount").value(0));
        call(get(BASE + JUNE + "&companyId=" + books.company()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAX_HSN_SUMMARY_COMPANY_NOT_FOUND"));
        call(get(BASE + JUNE + "&branchId=" + books.branch()), b).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAX_HSN_SUMMARY_BRANCH_NOT_FOUND"));
        call(get(BASE + "/options"), b).andExpect(status().isOk()).andExpect(jsonPath("$.branches.length()").value(0));
        call(get(BASE + JUNE), a).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));

        String accountant = staffBearer(a, "ACCOUNTANT");
        for (String path : new String[] { BASE + JUNE, BASE + "/options" }) {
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

    private Books books(SignedUp who, String branchCode) {
        UUID company = Uuids.v7();
        UUID fy = Uuids.v7();
        UUID branch = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", company, who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', ?, true, '1 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    branch, who.tenantId(), company, branchCode);
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, date '2026-04-01', date '2027-03-31', date '2026-04-01', now(), now())""",
                    fy, who.tenantId(), company);
            return null;
        });
        return new Books(company, branch, fy);
    }

    private UUID branch(SignedUp who, UUID company, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                    city, state_code, created_at, updated_at)
                values (?, ?, ?, 'Second shop', ?, false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                id, who.tenantId(), company, code));
        return id;
    }

    private UUID unit(SignedUp who, String code) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into unit (id, tenant_id, code, name, allows_decimal, is_active, created_at, updated_at)
                values (?, ?, ?, ?, false, true, now(), now())""", id, who.tenantId(), code, code + " name"));
        return id;
    }

    private UUID item(SignedUp who, String name, String hsn, UUID packUnit) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, name, hsn_code, pack_unit_id, created_at, updated_at)
                values (?, ?, ?, ?, ?, now(), now())""", id, who.tenantId(), name, hsn, packUnit));
        return id;
    }

    private UUID invoice(SignedUp who, Books books, String docNo, String date, String status) {
        UUID id = Uuids.v7();
        Timestamp posted = "DRAFT".equals(status) ? null : Timestamp.from(Instant.now());
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, status,
                    posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), books.branch(), books.company(), books.fy(), docNo, date, status, posted,
                cancelled ? Timestamp.from(Instant.now()) : null, cancelled ? "Test cancel" : null));
        return id;
    }

    /** One line; money and quantities in text so the test reads like the document. */
    private void line(SignedUp who, Books books, UUID invoice, int no, UUID item, String qty, String free,
            String rate, String taxable, String cgst, String sgst, String igst, String total) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty,
                    free_qty, rate, gst_rate, taxable, cgst, sgst, igst, line_total, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 'Snapshot name', ?::numeric, ?::numeric, 1, ?::numeric, ?::numeric,
                    ?::numeric, ?::numeric, ?::numeric, ?::numeric, now(), now())""",
                Uuids.v7(), who.tenantId(), books.branch(), invoice, no, item, qty, free, rate, taxable, cgst, sgst,
                igst, total));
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
