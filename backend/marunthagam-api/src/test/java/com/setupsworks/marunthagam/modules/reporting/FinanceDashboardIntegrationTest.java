package com.setupsworks.marunthagam.modules.reporting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
import org.testcontainers.junit.jupiter.Testcontainers;

/** The Financial dashboard (DSH-05) on PostgreSQL 17. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class FinanceDashboardIntegrationTest {

    private static final String URL = "/api/v1/dashboard/finance";

    @Test
    void totalsComeFromThisBusinessAlone() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "findasha", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "findashb", "items-terms");
        Books books = books(a);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        UUID customer = party(a, "Ravi");
        invoice(a, books, "INV-1", today, "RETAIL", "POSTED", customer, "Ravi", "112.00");
        invoice(a, books, "INV-2", today, "RETAIL", "DRAFT", null, "Walk in", "999.00");
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update(
                "update party set opening_balance = 250, opening_side = 'DR' where id = ?", customer));
        TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, opening_balance, opening_side, created_at, updated_at)
                values (?, ?, 'SUPPLIER', 'Medi Supplies', true, 300, 'CR', now(), now())""", Uuids.v7(), a.tenantId()));

        mvc.perform(get(URL).header("Authorization", a.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles[0].value").value("112.00"))
                .andExpect(jsonPath("$.tiles[4].value").value("250.00"))
                .andExpect(jsonPath("$.tiles[6].key").value("EXPENSES"))
                .andExpect(jsonPath("$.tiles[6].status").value("READY"))
                .andExpect(jsonPath("$.tiles[6].value").value("0.00"))
                .andExpect(jsonPath("$.tiles[10].key").value("PAYABLES"))
                .andExpect(jsonPath("$.tiles[10].value").value("300.00"))
                .andExpect(jsonPath("$.tiles[11].key").value("GST_LIABILITY"))
                .andExpect(jsonPath("$.tiles[11].value").value("0.00"))
                .andExpect(jsonPath("$.salesByPaymentMode[0].total").value("112.00"));
        mvc.perform(get(URL).header("Authorization", b.bearer())).andExpect(status().isOk())
                .andExpect(jsonPath("$.tiles[0].value").value("0.00"))
                .andExpect(jsonPath("$.tiles[4].value").value("0.00"))
                .andExpect(jsonPath("$.tiles[10].value").value("0.00"))
                .andExpect(jsonPath("$.salesByPaymentMode").isEmpty());
        mvc.perform(get(URL).header("Authorization", staffBearer(a, "ACCOUNTANT"))).andExpect(status().isOk());
        mvc.perform(get(URL).header("Authorization", staffBearer(a, "BRANCH_MANAGER")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("COMMON_PERMISSION_DENIED"));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    private record Books(UUID company, UUID branch, UUID branch2, UUID fy) {
    }

    private void invoice(SignedUp who, Books books, String docNo, LocalDate date, String type, String status,
            UUID party, String customer, String total) {
        boolean draft = "DRAFT".equals(status);
        boolean cancelled = "CANCELLED".equals(status);
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type,
                    party_id, customer_name, status, grand_total, posted_at, cancelled_at, cancel_reason, created_at,
                    updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::numeric, ?, ?, ?, ?, ?)""",
                Uuids.v7(), who.tenantId(), books.branch(), books.company(), books.fy(), docNo, Date.valueOf(date),
                type, party, customer, status, total, draft ? null : now, cancelled ? now : null,
                cancelled ? "Wrong" : null, now, now));
    }

    private String staffBearer(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email,
                passwordEncoder.encode("staff-pass-12345"), "Staff", Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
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

    private UUID party(SignedUp who, String name) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(Instant.now());
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, is_active, created_at, updated_at)
                values (?, ?, 'CUSTOMER', ?, true, ?, ?)""", id, who.tenantId(), name, now, now));
        return id;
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
}
