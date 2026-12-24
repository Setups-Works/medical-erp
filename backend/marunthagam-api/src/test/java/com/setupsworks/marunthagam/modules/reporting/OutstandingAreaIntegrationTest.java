package com.setupsworks.marunthagam.modules.reporting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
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

/** Outstanding by area / route / salesman (RPT-17): grouping, input rules, permission and no cross-tenant leakage. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class OutstandingAreaIntegrationTest {

    private static final String URL = "/api/v1/reports/outstanding/groups";

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    @Test
    void groupsOneBusinessOnly() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "areaa", "items-terms");
        SignedUp other = CrossTenantSupport.signUp(mvc, "areab", "items-terms");
        Books b = books(owner);
        UUID ravi = party(owner, "Ravi Medicals");
        UUID inv = invoice(owner, b, b.branch(), "INV-1", "2026-05-10", "POSTED", ravi, null);
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                "update sales_invoice set taxable_total = 100, gross_total = 100, grand_total = 100 where id = ?", inv));

        for (String by : new String[] { "AREA", "ROUTE", "SALESMAN" }) {
            call(get(URL + "?by=" + by), owner).andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value("100.0000"))
                    .andExpect(jsonPath("$.items[0].parties").value(1));
            call(get(URL + "?by=" + by), other).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        }
        call(get(URL + "?side=PAYABLE&by=ROUTE"), owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORTING_GROUPING_INVALID"));
        call(get(URL + "/export?by=AREA").header("Accept", "text/csv"), owner).andExpect(status().isOk());
        mvc.perform(get(URL + "?by=AREA").header("Authorization", staffBearer(owner, "BILLING_OPERATOR")))
                .andExpect(status().isForbidden());
        mvc.perform(get(URL + "?by=AREA")).andExpect(status().isUnauthorized());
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
