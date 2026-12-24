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
 * Discount report (RPT-15) on PostgreSQL 17: posted, discounted rows only, by medicine (line discounts) and by user
 * (bill discounts), percentages, filters, paging, permission and no leakage between businesses. Invoices are
 * inserted directly because nothing creates them yet. Synthetic data only.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class DiscountReportIntegrationTest {

    private static final String URL = "/api/v1/reports/discounts";

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void emptyUntilSomethingIsDiscounted() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "discempty", "items-terms");
        for (String path : new String[] { "/items", "/users" }) {
            call(get(URL + path), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0))
                    .andExpect(jsonPath("$.totalPages").value(0));
        }
    }

    @Test
    void discountByMedicineAndByUser() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "discsales", "items-terms");
        Books b = books(owner);
        UUID para = item(owner, "PARA500", "Paracetamol 500");
        UUID amox = item(owner, "AMOX250", "Amoxicillin 250");
        UUID asha = staffId(owner, "Asha Kumar");
        UUID ravi = staffId(owner, "Ravi Das");

        // Asha: INV-1 (Main, 10 May) and INV-2 (Second, 15 Jun). Ravi: INV-3 (Main, 20 Jun). INV-4 has no recorded user.
        UUID inv1 = invoice(owner, b, b.branch(), "INV-1", "2026-05-10", "POSTED", "200", "20", asha);
        line(owner, b.branch(), inv1, 1, para, "10", "10", "10");
        line(owner, b.branch(), inv1, 2, amox, "5", "20", "5");
        line(owner, b.branch(), inv1, 3, amox, "1", "50", "0");
        UUID inv2 = invoice(owner, b, b.branch2(), "INV-2", "2026-06-15", "POSTED", "100", "40", asha);
        line(owner, b.branch2(), inv2, 1, para, "10", "10", "40");
        UUID inv3 = invoice(owner, b, b.branch(), "INV-3", "2026-06-20", "POSTED", "50", "5", ravi);
        line(owner, b.branch(), inv3, 1, amox, "1", "50", "5");
        UUID inv4 = invoice(owner, b, b.branch(), "INV-4", "2026-06-21", "POSTED", "80", "8", null);
        line(owner, b.branch(), inv4, 1, para, "8", "10", "8");
        // Never counted: cancelled, draft, and a posted bill with no discount.
        UUID inv5 = invoice(owner, b, b.branch(), "INV-5", "2026-05-11", "CANCELLED", "500", "400", asha);
        line(owner, b.branch(), inv5, 1, para, "50", "10", "400");
        UUID inv6 = invoice(owner, b, b.branch(), "INV-6", "2026-05-12", "DRAFT", "500", "300", ravi);
        line(owner, b.branch(), inv6, 1, para, "50", "10", "300");
        UUID inv7 = invoice(owner, b, b.branch(), "INV-7", "2026-05-13", "POSTED", "70", "0", ravi);
        line(owner, b.branch(), inv7, 1, para, "7", "10", "0");

        // By medicine: Paracetamol 10 + 40 + 8 = 58 over gross 100 + 100 + 80 = 280 (20.71 %), 3 lines on 3 bills;
        // Amoxicillin 5 + 5 = 10 over 100 + 50 = 150 (6.67 %), 2 lines on 2 bills (the undiscounted line is not counted).
        call(get(URL + "/items"), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].itemName").value("Paracetamol 500"))
                .andExpect(jsonPath("$.items[0].discount").value("58.0000"))
                .andExpect(jsonPath("$.items[0].gross").value("280.0000"))
                .andExpect(jsonPath("$.items[0].discountPct").value("20.71"))
                .andExpect(jsonPath("$.items[0].lineCount").value(3))
                .andExpect(jsonPath("$.items[0].invoiceCount").value(3))
                .andExpect(jsonPath("$.items[1].itemCode").value("AMOX250"))
                .andExpect(jsonPath("$.items[1].discount").value("10.0000"))
                .andExpect(jsonPath("$.items[1].discountPct").value("6.67"))
                .andExpect(jsonPath("$.items[1].lineCount").value(2));

        // By user: Asha 20 + 40 = 60 over 300 (20.00 %); the unrecorded user 8 over 80; Ravi 5 over 50.
        call(get(URL + "/users"), owner).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].userName").value("Asha Kumar"))
                .andExpect(jsonPath("$.items[0].userId").value(asha.toString()))
                .andExpect(jsonPath("$.items[0].discount").value("60.0000"))
                .andExpect(jsonPath("$.items[0].gross").value("300.0000"))
                .andExpect(jsonPath("$.items[0].discountPct").value("20.00"))
                .andExpect(jsonPath("$.items[0].invoiceCount").value(2))
                .andExpect(jsonPath("$.items[1].discount").value("8.0000"))
                .andExpect(jsonPath("$.items[1].userName").doesNotExist())
                .andExpect(jsonPath("$.items[1].userId").doesNotExist())
                .andExpect(jsonPath("$.items[2].userName").value("Ravi Das"))
                .andExpect(jsonPath("$.items[2].discount").value("5.0000"));

        // Filters: branch, range (inclusive), search.
        call(get(URL + "/items?branchId=" + b.branch2()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].discount").value("40.0000"));
        call(get(URL + "/users?branchId=" + b.branch2()), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].userName").value("Asha Kumar"));
        call(get(URL + "/items?from=2026-06-15&to=2026-06-15"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].itemCode").value("PARA500"));
        call(get(URL + "/users?to=2026-04-30"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/items").param("q", " amox "), owner).andExpect(jsonPath("$.totalItems").value(1));
        call(get(URL + "/items").param("q", "%%"), owner).andExpect(jsonPath("$.totalItems").value(0));
        call(get(URL + "/users").param("q", "ravi"), owner).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].userName").value("Ravi Das"));
        call(get(URL + "/items?size=1&page=1"), owner).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].itemCode").value("AMOX250")).andExpect(jsonPath("$.totalPages").value(2));
        call(get(URL + "/users?size=1&page=9"), owner).andExpect(jsonPath("$.items.length()").value(0));

        // Bad input.
        for (String path : new String[] { "/items", "/users" }) {
            call(get(URL + path + "?from=2026-06-01&to=2026-05-01"), owner).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("REPORTING_RANGE_INVALID"));
            call(get(URL + path + "?q=a"), owner).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("REPORTING_SEARCH_TOO_SHORT"));
            call(get(URL + path + "?size=201"), owner).andExpect(status().isBadRequest());
            call(get(URL + path + "?page=-1"), owner).andExpect(status().isBadRequest());
        }
    }

    @Test
    void permissionAndAnotherTenant() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "disca", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "discb", "items-terms");
        Books books = books(a);
        UUID para = item(a, "PARA500", "Paracetamol 500");
        UUID inv = invoice(a, books, books.branch(), "INV-1", "2026-05-10", "POSTED", "100", "10", a.userId());
        line(a, books.branch(), inv, 1, para, "10", "10", "10");

        // Another business sees nothing of A's discounts, even naming A's branch.
        for (String path : new String[] { "/items", "/users" }) {
            call(get(URL + path), other).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
            call(get(URL + path + "?branchId=" + books.branch()), other)
                    .andExpect(jsonPath("$.totalItems").value(0));
        }

        String manager = staffBearer(a, "BRANCH_MANAGER");
        for (String path : new String[] { "/items", "/users" }) {
            mvc.perform(get(URL + path).header("Authorization", manager)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalItems").value(1));
        }
        for (String role : new String[] { "INVENTORY_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT" }) {
            String bearer = staffBearer(a, role);
            for (String path : new String[] { "/items", "/users" }) {
                mvc.perform(get(URL + path).header("Authorization", bearer)).andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
            }
        }
        mvc.perform(get(URL + "/items")).andExpect(status().isUnauthorized());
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

    /** One invoice header: gross and bill discount as given, the rest zero; created by {@code by}. */
    private UUID invoice(SignedUp who, Books books, UUID branch, String docNo, String date, String status, String gross,
            String discount, UUID by) {
        UUID id = Uuids.v7();
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, status,
                    gross_total, discount_total, taxable_total, cgst_total, sgst_total, round_off, grand_total,
                    posted_at, cancelled_at, cancel_reason, created_by, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?::numeric, ?::numeric, 0, 0, 0, 0, 0, ?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, status, gross, discount,
                draft ? null : Timestamp.from(Instant.now()), cancelled ? Timestamp.from(Instant.now()) : null,
                cancelled ? "Returned by the customer" : null, by));
        return id;
    }

    private void line(SignedUp who, UUID branch, UUID invoice, int lineNo, UUID item, String qty, String rate,
            String discount) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, rate,
                    discount, gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, 'snapshot', ?::numeric, ?::numeric, ?::numeric, 5, 10, 10.5, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, invoice, lineNo, item, qty, rate, discount));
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

    private UUID staffId(SignedUp owner, String name) {
        return TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(),
                UUID.randomUUID() + "@staff.test", passwordEncoder.encode("staff-pass-12345"), name, Set.of("PHARMACIST"),
                Instant.now())).getId());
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
