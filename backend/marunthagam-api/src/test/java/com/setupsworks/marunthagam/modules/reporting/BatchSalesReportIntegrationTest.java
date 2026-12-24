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
 * Batch-wise sales and traceability (RPT-14) on PostgreSQL 17: posted batched lines only, a batch is medicine + batch
 * number across branches (any case), who received it, filters, paging, permission and no leakage between businesses.
 * Invoices are inserted directly because nothing creates them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class BatchSalesReportIntegrationTest {

    private static final String URL = "/api/v1/reports/sales/batches";

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void emptyUntilSomethingIsSold() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "batchempty", "items-terms");
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
        call(get(URL + "/recipients").param("itemId", UUID.randomUUID().toString()).param("batchNo", "B1"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void batchesAndWhoReceivedThem() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "batchsales", "items-terms");
        Books b = books(owner);
        UUID para = item(owner, "PARA500", "Paracetamol 500");
        UUID amox = item(owner, "AMOX250", "Amoxicillin 250");
        UUID ravi = party(owner, "Ravi Medicals");

        UUID inv1 = invoice(owner, b, b.branch(), "INV-1", "2026-05-10", "POSTED", ravi, null);
        line(owner, b.branch(), inv1, 1, para, "PB-01", "2027-03-31", "10", "2");
        line(owner, b.branch(), inv1, 2, amox, "AB-07", "2027-01-31", "5", "0");
        // Same batch number in another branch, written in lower case, to a walk-in with a name on the bill.
        UUID inv2 = invoice(owner, b, b.branch2(), "INV-2", "2026-06-15", "POSTED", null, "Walk-in Meena");
        line(owner, b.branch2(), inv2, 1, para, "pb-01", "2027-03-31", "3", "0");
        // To nobody in particular.
        UUID inv3 = invoice(owner, b, b.branch(), "INV-3", "2026-06-20", "POSTED", null, null);
        line(owner, b.branch(), inv3, 1, para, "PB-01", "2027-03-31", "1", "0");
        // Never counted: cancelled, draft, and a line with no batch.
        UUID inv4 = invoice(owner, b, b.branch(), "INV-4", "2026-05-11", "CANCELLED", ravi, null);
        line(owner, b.branch(), inv4, 1, para, "PB-01", "2027-03-31", "99", "0");
        UUID inv5 = invoice(owner, b, b.branch(), "INV-5", "2026-05-12", "DRAFT", ravi, null);
        line(owner, b.branch(), inv5, 1, para, "PB-01", "2027-03-31", "98", "0");
        line(owner, b.branch(), inv5, 2, amox, null, null, "97", "0");

        // Two batches; Paracetamol PB-01 sold last (20 June), across branches and letter case: 10 + 3 + 1.
        call(get(URL), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].itemName").value("Paracetamol 500"))
                .andExpect(jsonPath("$.items[0].batchNo").value("PB-01"))
                .andExpect(jsonPath("$.items[0].expiryDate").value("2027-03-31"))
                .andExpect(jsonPath("$.items[0].qty").value("14.0000"))
                .andExpect(jsonPath("$.items[0].freeQty").value("2.0000"))
                .andExpect(jsonPath("$.items[0].invoiceCount").value(3))
                .andExpect(jsonPath("$.items[0].lastSoldOn").value("2026-06-20"))
                .andExpect(jsonPath("$.items[1].batchNo").value("AB-07"))
                .andExpect(jsonPath("$.items[1].qty").value("5.0000"));

        // Filters: branch, range (inclusive), search by batch no, medicine name or code.
        call(get(URL + "?branchId=" + b.branch2()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].qty").value("3.0000"));
        call(get(URL + "?from=2026-05-01&to=2026-05-31"), owner).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].itemName").value("Amoxicillin 250"))
                .andExpect(jsonPath("$.items[1].qty").value("10.0000"));
        call(get(URL + "?to=2026-04-30"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL).param("q", " ab-07 "), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemCode").value("AMOX250"));
        call(get(URL).param("q", "paracet"), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL).param("q", "%%"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].batchNo").value("AB-07")).andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "?size=1&page=9"), owner).andExpect(jsonPath("$.items.length()").value(0));

        // Who received PB-01 (any letter case): newest invoice first, three posted lines.
        call(get(URL + "/recipients").param("itemId", para.toString()).param("batchNo", "Pb-01"), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].docNo").value("INV-3"))
                .andExpect(jsonPath("$.items[0].customerName").doesNotExist())
                .andExpect(jsonPath("$.items[0].customerId").doesNotExist())
                .andExpect(jsonPath("$.items[1].docNo").value("INV-2"))
                .andExpect(jsonPath("$.items[1].customerName").value("Walk-in Meena"))
                .andExpect(jsonPath("$.items[1].branchName").value("Second shop"))
                .andExpect(jsonPath("$.items[1].qty").value("3.0000"))
                .andExpect(jsonPath("$.items[2].docNo").value("INV-1"))
                .andExpect(jsonPath("$.items[2].customerName").value("Ravi Medicals"))
                .andExpect(jsonPath("$.items[2].customerId").value(ravi.toString()))
                .andExpect(jsonPath("$.items[2].freeQty").value("2.0000"));
        call(get(URL + "/recipients").param("itemId", para.toString()).param("batchNo", "PB-01")
                .param("branchId", b.branch2().toString()), owner).andExpect(jsonPath("$.totalItems").value(1));
        // The same batch number of another medicine is a different batch.
        call(get(URL + "/recipients").param("itemId", amox.toString()).param("batchNo", "PB-01"), owner)
                .andExpect(jsonPath("$.totalItems").value(0));

        // Bad input.
        call(get(URL + "?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
        call(get(URL + "?q=a"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_SEARCH_TOO_SHORT"));
        call(get(URL + "?size=201"), owner).andExpect(status().isBadRequest());
        call(get(URL + "/recipients").param("itemId", para.toString()).param("batchNo", "  "), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_BATCH_NO_INVALID"));
        call(get(URL + "/recipients").param("itemId", para.toString()).param("batchNo", "x".repeat(41)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORTING_BATCH_NO_INVALID"));
        call(get(URL + "/recipients").param("batchNo", "PB-01"), owner).andExpect(status().isBadRequest());
        call(get(URL + "/recipients").param("itemId", "nope").param("batchNo", "PB-01"), owner)
                .andExpect(status().isBadRequest());
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "batcha", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "batchb", "items-terms");
        Books books = books(a);
        UUID para = item(a, "PARA500", "Paracetamol 500");
        UUID inv = invoice(a, books, books.branch(), "INV-1", "2026-05-10", "POSTED", null, "Someone");
        line(a, books.branch(), inv, 1, para, "PB-01", "2027-03-31", "10", "0");

        // Another business sees nothing of A's batches or recipients, even naming A's medicine and branch.
        call(get(URL), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "?branchId=" + books.branch()), other).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/recipients").param("itemId", para.toString()).param("batchNo", "PB-01"), other)
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));

        for (String role : new String[] { "BRANCH_MANAGER", "INVENTORY_MANAGER" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1));
            mvc.perform(get(URL + "/recipients").param("itemId", para.toString()).param("batchNo", "PB-01")
                    .header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1));
        }
        for (String role : new String[] { "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = staffBearer(a, role);
            mvc.perform(get(URL).header("Authorization", bearer)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            mvc.perform(get(URL + "/recipients").param("itemId", para.toString()).param("batchNo", "PB-01")
                    .header("Authorization", bearer)).andExpect(status().isForbidden());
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

    private UUID party(SignedUp who, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'CUSTOMER', ?, true, ?, ?)""", id, who.tenantId(), name, now, now));
        return id;
    }

    /** One invoice header with zero money; the lines carry the figures this report reads. */
    private UUID invoice(SignedUp who, Books books, UUID branch, String docNo, String date, String status, UUID party,
            String customerName) {
        UUID id = Uuids.v7();
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    customer_name, status, gross_total, discount_total, taxable_total, cgst_total, sgst_total,
                    round_off, grand_total, posted_at, cancelled_at, cancel_reason, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?, 0, 0, 0, 0, 0, 0, 0, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, party, customerName, status,
                draft ? null : Timestamp.from(Instant.now()), cancelled ? Timestamp.from(Instant.now()) : null,
                cancelled ? "Returned by the customer" : null));
        return id;
    }

    private void line(SignedUp who, UUID branch, UUID invoice, int lineNo, UUID item, String batchNo, String expiry,
            String qty, String free) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, batch_no,
                    expiry_date, qty, free_qty, rate, gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 'snapshot', ?, ?::date, ?::numeric, ?::numeric, 10, 5, 10, 10.5, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, invoice, lineNo, item, batchNo, expiry, qty, free));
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
