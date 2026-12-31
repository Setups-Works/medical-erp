package com.setupsworks.marunthagam.modules.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Customer and product intelligence (/reports/intelligence, ANX-04, ANX-10) on PostgreSQL 17: flags, refill dates, falling medicines, drill-down, permissions and another tenant. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class IntelligenceIntegrationTest {

    private static final String CUSTOMERS = "/api/v1/reports/intelligence/customers";
    private static final String CUSTOMER = "/api/v1/reports/intelligence/customers/{id}";
    private static final String CUSTOMERS_CSV = "/api/v1/reports/intelligence/customers/export";
    private static final String REFILLS = "/api/v1/reports/intelligence/refills";
    private static final String MEDICINES = "/api/v1/reports/intelligence/medicines";
    private static final String MEDICINE = "/api/v1/reports/intelligence/medicines/{id}";
    private static final String MEDICINES_CSV = "/api/v1/reports/intelligence/medicines/export";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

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

    private static String daysAgo(int n) {
        return LocalDate.now(IST).minusDays(n).toString();
    }

    @Test
    void flagsCustomersAndPredictsRefills() throws Exception {
        SignedUp owner = CrossTenantSupport.signUp(mvc, "intel", "items-terms");
        Books books = books(owner);
        UUID item = item(owner, "MET500", "Metformin 500");
        UUID late = party(owner, "CUSTOMER", "Late Customer", "C1", "9000000001");
        UUID gone = party(owner, "CUSTOMER", "Gone Customer", "C2", "9000000002");
        UUID regular = party(owner, "CUSTOMER", "Regular Customer", "C3", "9000000003");
        int n = 0;
        for (int day : new int[] { 100, 70, 40 }) {
            line(owner, books.branch(), invoice(owner, books, books.branch(), late, "L" + ++n, daysAgo(day), "POSTED", "100", null), 1, item, "Metformin 500");
        }
        for (int day : new int[] { 65, 35, 5 }) {
            line(owner, books.branch(), invoice(owner, books, books.branch(), regular, "R" + ++n, daysAgo(day), "POSTED", "100", null), 1, item, "Metformin 500");
        }
        invoice(owner, books, books.branch(), gone, "G1", daysAgo(120), "POSTED", "500", null);
        creditTerms(owner, regular, 30, "310");

        call(get(CUSTOMERS), owner).andExpect(status().isOk()).andExpect(jsonPath("$.creditVisible").value(true)).andExpect(jsonPath("$.branches.length()").value(1))
                .andExpect(jsonPath("$.items[?(@.name=='Gone Customer')].flags[0]").value("LAPSED"));
        // 300 owed of 310: close to the limit, though the buying is regular.
        call(get(CUSTOMERS).param("flag", "NEAR_LIMIT"), owner).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].name").value("Regular Customer"))
                .andExpect(jsonPath("$.items[0].outstanding").value("300.00"));
        call(get(CUSTOMERS).param("flag", "NONSENSE"), owner).andExpect(status().isBadRequest());
        call(get(CUSTOMERS).param("q", "a"), owner).andExpect(status().isBadRequest());

        // Every 30 days: 40 days away is late (20% grace), 5 days away is still to come.
        call(get(REFILLS), owner).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.items[0].customerName").value("Late Customer"))
                .andExpect(jsonPath("$.items[0].state").value("LATE")).andExpect(jsonPath("$.items[0].usualGapDays").value(30))
                .andExpect(jsonPath("$.items[0].expected").value(daysAgo(10))).andExpect(jsonPath("$.items[1].state").value("UPCOMING"));
        call(get(CUSTOMER, late), owner).andExpect(status().isOk()).andExpect(jsonPath("$.bills.length()").value(3)).andExpect(jsonPath("$.medicines[0].itemName").value("Metformin 500"));
        call(get(MEDICINES), owner).andExpect(status().isOk());
        call(get(MEDICINE, item), owner).andExpect(status().isOk()).andExpect(jsonPath("$.bills.length()").value(6)).andExpect(jsonPath("$.name").value("Metformin 500"));
        String csv = call(get(CUSTOMERS_CSV), owner).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv).contains("Gone Customer");
        call(get(MEDICINES_CSV), owner).andExpect(status().isOk());

        // The accountant has the page but only through the branches they work at.
        String accountant = staffBearer(owner, "ACCOUNTANT", books.branch());
        mvc.perform(get(CUSTOMERS).header("Authorization", accountant)).andExpect(status().isOk());
        String cashier = staffBearer(owner, "BILLING_OPERATOR", books.branch());
        for (String path : new String[] { CUSTOMERS, REFILLS, MEDICINES, CUSTOMERS_CSV, MEDICINES_CSV }) {
            mvc.perform(get(path).header("Authorization", cashier)).andExpect(status().isForbidden());
        }
    }

    @Test
    void anotherTenantSeesNothing() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "intela", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "intelb", "items-terms");
        Books books = books(a);
        UUID item = item(a, "X1", "Secret medicine");
        UUID customer = party(a, "CUSTOMER", "Secret Customer", "S1", "9000000009");
        for (int day : new int[] { 160, 130, 100 }) {
            line(a, books.branch(), invoice(a, books, books.branch(), customer, "S" + day, daysAgo(day), "POSTED", "100", null), 1, item, "Secret medicine");
        }
        call(get(CUSTOMERS), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(CUSTOMERS), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(REFILLS), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(MEDICINES), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        call(get(CUSTOMER, customer), b).andExpect(status().isNotFound());
        call(get(MEDICINE, item), b).andExpect(status().isNotFound());
        call(get(CUSTOMERS).param("branchId", books.branch().toString()), b).andExpect(status().isBadRequest());
        assertThat(call(get(CUSTOMERS_CSV), b).andReturn().getResponse().getContentAsString()).doesNotContain("Secret");
        assertThat(call(get(MEDICINES_CSV), b).andReturn().getResponse().getContentAsString()).doesNotContain("Secret");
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

    private UUID party(SignedUp who, String type, String name, String code, String phone) {
        Timestamp now = Timestamp.from(Instant.now());
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into party (id, tenant_id, party_type, name, code, phone, is_active, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, true, ?, ?)""", id, who.tenantId(), type, name, code, phone, now, now));
        return id;
    }

    private void creditTerms(SignedUp who, UUID party, int days, String limit) {
        UUID group = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("""
                    insert into party_group (id, tenant_id, name, is_active, created_at, updated_at)
                    values (?, ?, 'Regulars', true, now(), now())""", group, who.tenantId());
            return jdbc.update("update party set credit_days = ?, credit_limit = ?::numeric, party_group_id = ? where id = ?",
                    days, limit, group, party);
        });
    }

    private UUID item(SignedUp who, String code, String name) {
        UUID id = Uuids.v7();
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into item (id, tenant_id, code, name, hsn_code, is_active, created_at, updated_at)
                values (?, ?, ?, ?, '3004', true, now(), now())""", id, who.tenantId(), code, name));
        return id;
    }

    private UUID invoice(SignedUp who, Books books, UUID branch, UUID customer, String docNo, String date, String status,
            String grand, String paymentMode) {
        UUID id = Uuids.v7();
        boolean cancelled = "CANCELLED".equals(status);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, party_id,
                    status, taxable_total, grand_total, payment_mode_label, posted_at, cancelled_at, cancel_reason,
                    created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::date, ?, ?, ?::numeric, ?::numeric, ?, ?, ?, ?, now(), now())""",
                id, who.tenantId(), branch, books.company(), books.fy(), docNo, date, customer, status, grand, grand,
                paymentMode, "DRAFT".equals(status) ? null : Timestamp.from(Instant.now()),
                cancelled ? Timestamp.from(Instant.now()) : null, cancelled ? "Synthetic test cancel" : null));
        return id;
    }

    private void line(SignedUp who, UUID branch, UUID invoice, int lineNo, UUID item, String name) {
        TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.update("""
                insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, qty, rate,
                    gst_rate, taxable, line_total, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, 1, 10, 5, 10, 10.5, now(), now())""",
                Uuids.v7(), who.tenantId(), branch, invoice, lineNo, item, name));
    }

    private String staffBearer(SignedUp owner, String role, UUID branch) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        AppUser user = TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(),
                email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        if (branch != null) {
            TenantContext.callAs(owner.tenantId(), owner.userId(), () -> jdbc.update(
                    "insert into user_branch (user_id, tenant_id, branch_id, created_at) values (?, ?, ?, now())",
                    user.getId(), owner.tenantId(), branch));
        }
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }
}
