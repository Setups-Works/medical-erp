package com.setupsworks.marunthagam.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Financial year closing (PLT-04): the next year, the blockers, the carry-forward record, the lock it makes, reopening and cross-tenant. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class YearClosingIntegrationTest {

    private static final String BASE = "/api/v1/year-closing";
    private static final String BOOKS = "/api/v1/accounting/cash-entries";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void aYearThatHasEndedClosesWithItsCarryForwardLocksItsDatesAndReopens() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "yearclose", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "yearcloseb", "items-terms");
        LocalDate today = LocalDate.now(IST);
        LocalDate start = today.minusDays(400);
        LocalDate end = today.minusDays(35);
        UUID company = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        UUID fy1 = UUID.randomUUID();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())",
                    company, a.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())",
                    branch, a.tenantId(), company);
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, ?, ?, ?, now(), now())", fy1, a.tenantId(), company, Date.valueOf(start),
                    Date.valueOf(end), Date.valueOf(start));
            return null;
        });
        String list = call(get(BOOKS + "?type=EXPENSE"), a).andReturn().getResponse().getContentAsString();
        String income = call(get(BOOKS + "?type=INCOME"), a).andReturn().getResponse().getContentAsString();
        String rent = JsonPath.read(list, "$.accounts[0].id");
        String earned = JsonPath.read(income, "$.accounts[0].id");
        String cash = JsonPath.<List<String>>read(list, "$.moneyLedgers[?(@.name == 'Cash')].id").getFirst();
        // The year's books: income 1000, expense 300 on dates inside it, and stock of 5 packs bought inside it.
        entry(a, "INCOME", earned, cash, "1000.00", start.plusDays(10).toString());
        entry(a, "EXPENSE", rent, cash, "300.00", start.plusDays(20).toString());
        UUID item = Uuids.v7();
        UUID batch = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Sample', true, now(), now())", item, a.tenantId());
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'B1', current_date + 400, 20, 8, 'ACTIVE', now(), now())", batch, a.tenantId(), branch, item);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 5, now(), now())", batch, a.tenantId(), branch);
            jdbc.update("insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type, occurred_at, created_at) values (?, ?, ?, ?, 5, 'OPENING', ?::timestamptz, now())", Uuids.v7(), a.tenantId(), branch, batch,
                    start.plusDays(5) + "T10:00:00+05:30");
            return null;
        });

        // The list: the year has ended but the next one is missing, so closing is blocked with the reason.
        String years = call(get(BASE + "/years"), a).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].ended").value(true)).andExpect(jsonPath("$.items[0].hasNext").value(false))
                .andExpect(jsonPath("$.items[0].canClose").value(false)).andExpect(jsonPath("$.companies[0].canStartNext").value(true)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(years, "$.items[0].closeBlocker")).contains("Start the next financial year first");
        close(a, fy1, 0, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("YEAR_CLOSE_BLOCKED"));
        call(get(BASE + "/years/" + fy1 + "/closing"), a).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("YEAR_CLOSING_NOT_FOUND"));

        // Start the next year: the day after, a year long; a second start is too early only when the current one still runs long.
        send(a, BASE + "/years", "{\"companyId\":\"" + UUID.randomUUID() + "\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("YEAR_COMPANY_INVALID"));
        String started = send(a, BASE + "/years", "{\"companyId\":\"" + company + "\"}").andExpect(status().isCreated()).andExpect(jsonPath("$.year.startDate").value(end.plusDays(1).toString())).andExpect(jsonPath("$.year.endDate").value(end.plusDays(1).plusYears(1).minusDays(1).toString()))
                .andReturn().getResponse().getContentAsString();
        String fy2 = JsonPath.read(started, "$.year.id");
        send(a, BASE + "/years", "{\"companyId\":\"" + company + "\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("YEAR_START_TOO_EARLY"));
        // The next year can't be closed (not ended); the first can, but the version is checked.
        close(a, UUID.fromString(fy2), 0, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("YEAR_CLOSE_BLOCKED"));
        close(a, fy1, 9, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        close(a, fy1, 0, "{\"note\":\"" + "x".repeat(201) + "\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("YEAR_NOTE_INVALID"));
        String closed = close(a, fy1, 0, "{\"note\":\"Audited\"}").andExpect(status().isOk()).andExpect(jsonPath("$.year.status").value("CLOSED")).andExpect(jsonPath("$.year.closing.income").value("1000.00")).andExpect(jsonPath("$.year.closing.expense").value("300.00"))
                .andExpect(jsonPath("$.year.closing.netProfit").value("700.00")).andExpect(jsonPath("$.year.closing.stockValue").value("40.00")).andExpect(jsonPath("$.stock[0].qty").value("5.000")).andExpect(jsonPath("$.stock[0].value").value("40.00"))
                .andExpect(jsonPath("$.stockLines").value(1)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(closed, "$.ledgers[?(@.kind == 'INCOME')].yearMovement")).containsExactly("-1000.00");
        assertThat(JsonPath.<List<String>>read(closed, "$.ledgers[?(@.name == 'Cash')].balance")).containsExactly("700.00");
        close(a, fy1, 1, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("YEAR_CLOSE_BLOCKED"));
        call(get(BASE + "/years/" + fy1 + "/closing"), a).andExpect(status().isOk()).andExpect(jsonPath("$.year.closing.netProfit").value("700.00"));
        // The next year's number series carried over (none were set up here), the lock keeps the closed year's dates shut, today's are open.
        entry(a, "EXPENSE", rent, cash, "10.00", start.plusDays(30).toString()).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("PERIOD_LOCKED"));
        entry(a, "EXPENSE", rent, cash, "10.00", today.toString()).andExpect(status().isOk());
        assertThat(count(a, "select count(*) from period_lock where status = 'LOCKED'")).isEqualTo(1);

        // Reopen: its own permission and a reason; the lock lifts; an accountant may close but not reopen.
        String accountant = staff(a, "ACCOUNTANT");
        mvc.perform(post(BASE + "/years/" + fy1 + "/reopen").header("Authorization", accountant).header("If-Match", "\"1\"").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"A late bill\"}")).andExpect(status().isForbidden());
        reopen(a, fy1, 9, "{\"reason\":\"A late bill\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COMMON_VERSION_CONFLICT"));
        reopen(a, fy1, 1, "{\"reason\":\"ab\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("YEAR_REOPEN_REASON_INVALID"));
        reopen(a, fy1, 1, "{\"reason\":\"A late supplier bill must be booked\"}").andExpect(status().isOk()).andExpect(jsonPath("$.year.status").value("OPEN"));
        reopen(a, fy1, 2, "{\"reason\":\"again please\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("YEAR_NOT_CLOSED"));
        entry(a, "EXPENSE", rent, cash, "10.00", start.plusDays(30).toString()).andExpect(status().isOk());
        assertThat(count(a, "select count(*) from period_lock where status = 'LOCKED'")).isEqualTo(0);
        // The new entry shows once it is closed again (a fresh snapshot).
        close(a, fy1, 2, "{}").andExpect(status().isOk()).andExpect(jsonPath("$.year.closing.expense").value("310.00")).andExpect(jsonPath("$.year.closing.netProfit").value("690.00"));

        // Another business sees nothing of it.
        call(get(BASE + "/years"), b).andExpect(jsonPath("$.items.length()").value(0));
        call(get(BASE + "/years/" + fy1 + "/closing"), b).andExpect(status().isNotFound());
        close(b, fy1, 0, "{}").andExpect(status().isNotFound());
        send(b, BASE + "/years", "{\"companyId\":\"" + company + "\"}").andExpect(status().isBadRequest());
    }

    @Test
    void theNextYearStartsByItselfShortlyBeforeTheCurrentOneEnds() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "yearauto", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "yearautob", "items-terms");
        LocalDate today = LocalDate.now(IST);
        year(a, today.plusDays(3)); // ends within the week
        year(b, today.plusDays(60)); // too early
        assertThat(TenantContext.callAs(a.tenantId(), null, closing::startDue)).isEqualTo(1);
        assertThat(TenantContext.callAs(a.tenantId(), null, closing::startDue)).isZero();
        assertThat(TenantContext.callAs(b.tenantId(), null, closing::startDue)).isZero();
        assertThat(count(a, "select count(*) from financial_year where tenant_id = '" + a.tenantId() + "'")).isEqualTo(2);
        assertThat(count(a, "select count(*) from financial_year where tenant_id = '" + a.tenantId() + "' and start_date = '" + today.plusDays(4) + "'")).isEqualTo(1);
        assertThat(count(b, "select count(*) from financial_year where tenant_id = '" + b.tenantId() + "'")).isEqualTo(1);
    }

    @Autowired
    com.setupsworks.marunthagam.modules.accounting.service.YearClosingService closing;

    private void year(SignedUp who, LocalDate end) {
        UUID company = UUID.randomUUID();
        LocalDate start = end.minusYears(1).plusDays(1);
        TenantContext.callAs(who.tenantId(), who.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())",
                    company, who.tenantId());
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, ?, ?, ?, now(), now())", UUID.randomUUID(), who.tenantId(), company, Date.valueOf(start),
                    Date.valueOf(end), Date.valueOf(start));
            return null;
        });
    }

    private ResultActions entry(SignedUp who, String type, String account, String money, String amount, String date) throws Exception {
        return mvc.perform(post(BOOKS).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"%s\",\"type\":\"%s\",\"date\":\"%s\",\"accountId\":\"%s\",\"moneyId\":\"%s\",\"amount\":\"%s\",\"narration\":\"Test\"}".formatted(UUID.randomUUID(), type, date, account, money, amount)));
    }

    private ResultActions close(SignedUp who, UUID id, long version, String json) throws Exception {
        return mvc.perform(post(BASE + "/years/" + id + "/close").header("Authorization", who.bearer()).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions reopen(SignedUp who, UUID id, long version, String json) throws Exception {
        return mvc.perform(post(BASE + "/years/" + id + "/reopen").header("Authorization", who.bearer()).header("If-Match", "\"" + version + "\"").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions send(SignedUp who, String url, String json) throws Exception {
        return mvc.perform(post(url).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private long count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, java.util.Set.of(role), java.time.Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
