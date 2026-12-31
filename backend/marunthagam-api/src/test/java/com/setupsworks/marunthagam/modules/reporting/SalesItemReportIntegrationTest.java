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
 * Item-wise sales (RPT-02) on PostgreSQL 17: posted invoices only, sums per medicine, filters, paging, permission and
 * no leakage between businesses. Invoices are inserted directly because nothing creates them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class SalesItemReportIntegrationTest {

    private static final String URL = "/api/v1/reports/sales/items";

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void emptyUntilSomethingIsSold() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "salesitemempty", "items-terms");
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    void sumsPostedInvoicesPerMedicineWithFilters() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "salesitem", "items-terms");
        Books b = books(owner);
        UUID para = item(owner, "PARA500", "Paracetamol 500");
        UUID amox = item(owner, "AMOX250", "Amoxicillin 250");
        UUID cough = item(owner, "COUGH1", "Cough syrup");

        UUID inv1 = invoice(owner, b, b.branch(), "INV-1", "2026-05-10", "POSTED");
        line(owner, b.branch(), inv1, 1, para, "10", "2", "100", "105");
        line(owner, b.branch(), inv1, 2, amox, "5", "0", "300", "315");
        UUID inv2 = invoice(owner, b, b.branch2(), "INV-2", "2026-06-15", "POSTED");
        line(owner, b.branch2(), inv2, 1, para, "20", "0", "250", "262.5");
        // Never counted: a cancelled and a draft invoice.
        UUID inv3 = invoice(owner, b, b.branch(), "INV-3", "2026-05-11", "CANCELLED");
        line(owner, b.branch(), inv3, 1, cough, "99", "0", "999", "1048.95");
        UUID inv4 = invoice(owner, b, b.branch(), "INV-4", "2026-05-12", "DRAFT");
        line(owner, b.branch(), inv4, 1, cough, "98", "0", "998", "1047.9");

        // Biggest taxable first: Paracetamol 350 (2 invoices) then Amoxicillin 300.
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].itemName").value("Paracetamol 500"))
                .andExpect(jsonPath("$.items[0].itemCode").value("PARA500"))
                .andExpect(jsonPath("$.items[0].qty").value("30.0000"))
                .andExpect(jsonPath("$.items[0].freeQty").value("2.0000"))
                .andExpect(jsonPath("$.items[0].invoiceCount").value(2))
                .andExpect(jsonPath("$.items[0].taxable").value("350.0000"))
                .andExpect(jsonPath("$.items[0].total").value("367.5000"))
                .andExpect(jsonPath("$.items[1].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.items[1].taxable").value("300.0000"));

        // Branch, date range and search narrow it; the range is inclusive on the invoice date.
        call(get(URL + "?branchId=" + b.branch2()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].qty").value("20.0000"));
        call(get(URL + "?from=2026-05-01&to=2026-05-31"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.items[1].taxable").value("100.0000"));
        call(get(URL + "?from=2026-06-15&to=2026-06-15"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "?from=2026-07-01"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL).param("q", " amox "), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemCode").value("AMOX250"));
        call(get(URL + "?q=para500"), owner).andExpect(jsonPath("$.totalItems").value(1));
        // % and _ are literal, not wildcards.
        call(get(URL).param("q", "%%"), owner).andExpect(jsonPath("$.totalItems").value(0));

        // Paging.
        call(get(URL + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "?size=1&page=9"), owner).andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalItems").value(2));

        // Bad input.
        call(get(URL + "?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_SEARCH_TOO_SHORT"));
        call(get(URL + "?size=201"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?page=-1"), owner).andExpect(status().isBadRequest());
        call(get(URL + "?from=nope"), owner).andExpect(status().isBadRequest());
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "salesitema", "items-terms");
        SignedUp bTenant = CrossTenantSupport.signUp(mvc, "salesitemb", "items-terms");
        Books books = books(a);
        UUID para = item(a, "PARA500", "Paracetamol 500");
        UUID inv = invoice(a, books, books.branch(), "INV-1", "2026-05-10", "POSTED");
        line(a, books.branch(), inv, 1, para, "10", "0", "100", "105");

        // Another business sees nothing of A's sales, even naming A's branch.
        call(get(URL), bTenant).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?branchId=" + books.branch()), bTenant).andExpect(jsonPath("$.totalItems").value(0));

        // OW BM IM may; the pharmacist, billing operator and accountant may not.
        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1));
        }
        for (String role : new String[] { "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            mvc.perform(get(URL).header("Authorization", staffBearer(a, role))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        }
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }

    private Books books(SignedUp who) {
        Books books = new Books(Uuids.v7(), Uuids.v7(), Uuids.v7(), Uuids.v7());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city,
                                         state_code, created_at, updated_at)
                    values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai',
                            '33', now(), now())""", books.company(), who.tenantId());
            jdbc.update("""
                    insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin,
                                        city, state_code, created_at, updated_at)
                    values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now()),
                           (?, ?, ?, 'Second shop', 'SEC', false, '2 Test Street', '600001', 'Chennai', '33', now(), now())""",
                    books.branch(), who.tenantId(), books.company(), books.branch2(), who.tenantId(), books.company());
            jdbc.update("""
                    insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date,
                                                created_at, updated_at)
                    values (?, ?, ?, '2026-04-01', '2027-03-31', '2026-04-01', now(), now())""",
                    books.fy(), who.tenantId(), books.company());
            return null;
        });
        return books;
    }

    private UUID item(SignedUp who, String code, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, hsn_code, is_active, created_at, updated_at)
                values (?, ?, ?, ?, '3004', true, now(), now())""", id, who.tenantId(), code, name));
        return id;
    }

    /** One invoice header with zero money; the lines carry the figures this report reads. */
    private UUID invoice(SignedUp who, Books books, UUID branch, String docNo, String date, String status) {
        UUID id = Uuids.v7();
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, status,
                    gross_total, discount_total, taxable_total, cgst_total, sgst_total, round_off, grand_total,
                    posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, 0, 0, 0, 0, 0, 0, 0, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, status,
                draft ? null : Timestamp.from(Instant.now()), cancelled ? Timestamp.from(Instant.now()) : null,
                cancelled ? "Returned by the customer" : null));
        return id;
    }

    private void line(SignedUp who, UUID branch, UUID invoice, int lineNo, UUID item, String qty, String free,
            String taxable, String total) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, free_qty,
                    rate, gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 'snapshot', ?::numeric, ?::numeric, 10, 5, ?::numeric, ?::numeric, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, invoice, lineNo, item, qty, free, taxable, total));
    }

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
