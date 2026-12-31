package com.setupsworks.marunthagam.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.AlertSource;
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

/** Income-tax overview (ACX-10): figures from the books, the estimate, payments, the reminder, permissions and cross-tenant. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class IncomeTaxOverviewIntegrationTest {

    private static final String BASE = "/api/v1/accounting/income-tax";
    private static final String PAN = "ABCDE1234F";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    List<AlertSource> alerts;

    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    private final int year = today.getMonthValue() < 4 ? today.getYear() - 1 : today.getYear();

    @Test
    void figuresComeFromTheBooksAndAgreeWithTheFinalAccounts() throws Exception {
        SignedUp a = business("taxbooks");
        String expense = body(get("/api/v1/accounting/cash-entries?type=EXPENSE"), a);
        String income = body(get("/api/v1/accounting/cash-entries?type=INCOME"), a);
        String cash = JsonPath.<List<String>>read(expense, "$.moneyLedgers[?(@.name == 'Cash')].id").getFirst();
        entry(a, "INCOME", JsonPath.read(income, "$.accounts[0].id"), cash, "1000.00");
        entry(a, "EXPENSE", JsonPath.read(expense, "$.accounts[0].id"), cash, "300.00");
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            // The income ledger moves to a group of the business's own under Sales Accounts, so it counts as turnover.
            UUID sales = jdbc.queryForObject("select id from ledger_group where tenant_id = ? and system_code = 'SALES_ACCOUNTS'", UUID.class, a.tenantId());
            UUID group = UUID.randomUUID();
            jdbc.update("insert into ledger_group (id, tenant_id, parent_id, name, nature, affects_gross_profit, sort_order, created_at, updated_at) values (?, ?, ?, 'Counter sales', 'INCOME', true, 999, now(), now())", group, a.tenantId(), sales);
            jdbc.update("update ledger_account set group_id = ? where tenant_id = ? and id = ?", group, a.tenantId(), UUID.fromString(JsonPath.read(income, "$.accounts[0].id")));
            return null;
        });
        call(get(BASE), a).andExpect(status().isOk()).andExpect(jsonPath("$.taxYear").value(year)).andExpect(jsonPath("$.pan").value(PAN)).andExpect(jsonPath("$.taxpayers[0].names").value("Test Medicals")).andExpect(jsonPath("$.books.turnover").value("1000.00"))
                .andExpect(jsonPath("$.books.profit").value("700.00")).andExpect(jsonPath("$.yearBefore.turnover").value("0.00")).andExpect(jsonPath("$.estimate").doesNotExist()).andExpect(jsonPath("$.instalments.length()").value(4))
                .andExpect(jsonPath("$.instalments[3].dueOn").value((year + 1) + "-03-15")).andExpect(jsonPath("$.instalments[3].status").doesNotExist());
        call(get("/api/v1/accounting/final-accounts?from=" + year + "-04-01&to=" + today), a).andExpect(jsonPath("$.netProfit").value("700.00"));
    }

    @Test
    void anEstimateGivesAmountsAndPaymentsReduceThem() throws Exception {
        SignedUp a = business("taxplan");
        save(a, "REGULAR", "110000", "10000", null).andExpect(status().isOk()).andExpect(jsonPath("$.needed").value(true)).andExpect(jsonPath("$.estimate.payable").value("100000.00")).andExpect(jsonPath("$.instalments[0].target").value("15000.00"))
                .andExpect(jsonPath("$.instalments[3].toPay").value("100000.00"));
        // A change names the version it saw.
        save(a, "REGULAR", "50000", "", null).andExpect(status().isPreconditionRequired());
        save(a, "PRESUMPTIVE", "50000", "", "\"7\"").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INCOME_TAX_CHANGED"));
        save(a, "PRESUMPTIVE", "50000", "", "\"0\"").andExpect(status().isOk()).andExpect(jsonPath("$.instalments.length()").value(1)).andExpect(jsonPath("$.instalments[0].target").value("50000.00"));
        // Below the minimum no advance tax is payable.
        save(a, "PRESUMPTIVE", "9999.99", "", "\"1\"").andExpect(status().isOk()).andExpect(jsonPath("$.needed").value(false)).andExpect(jsonPath("$.instalments[0].target").doesNotExist());
        save(a, "PRESUMPTIVE", "10000", "", "\"2\"").andExpect(jsonPath("$.needed").value(true));

        UUID id = UUID.randomUUID();
        pay(a, id, today, "4000.50", "00123").andExpect(status().isOk()).andExpect(jsonPath("$.paid").value("4000.50")).andExpect(jsonPath("$.instalments[0].toPay").value("5999.50"));
        pay(a, id, today, "4000.50", "00123").andExpect(status().isOk()).andExpect(jsonPath("$.payments.length()").value(1));
        pay(a, id, today, "4001.00", "00123").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INCOME_TAX_PAYMENT_ID_USED"));
        call(delete(BASE + "/payments/" + id), a).andExpect(status().isOk()).andExpect(jsonPath("$.paid").value("0.00"));
        call(delete(BASE + "/payments/" + id), a).andExpect(status().isNotFound());
        assertThat(TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject("select count(*) from audit_log where entity_type = 'ADVANCE_TAX'", Long.class))).isEqualTo(6);
    }

    @Test
    void wrongInputIsRefused() throws Exception {
        SignedUp a = business("taxbad");
        save(a, "OTHER", "1", "", null).andExpect(status().is4xxClientError());
        save(a, "REGULAR", "-1", "", null).andExpect(status().is4xxClientError());
        pay(a, UUID.randomUUID(), today, "0", "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INCOME_TAX_AMOUNT_INVALID"));
        pay(a, UUID.randomUUID(), today.plusDays(1), "10", "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INCOME_TAX_PAID_ON_INVALID"));
        pay(a, UUID.randomUUID(), LocalDate.of(year, 3, 31), "10", "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INCOME_TAX_PAID_ON_INVALID"));
        call(get(BASE + "?taxYear=" + (year + 1)), a).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INCOME_TAX_YEAR_INVALID"));
        call(get(BASE + "?taxYear=2015"), a).andExpect(status().isBadRequest());
        call(get(BASE + "?pan=ZZZZZ9999Z"), a).andExpect(status().isNotFound());
        // An older year follows the law of that year.
        call(get(BASE + "?taxYear=2024"), a).andExpect(status().isOk()).andExpect(jsonPath("$.books.to").value("2025-03-31")).andExpect(jsonPath("$.law").value("Income-tax Act 1961, sections 208 and 211"));
    }

    @Test
    void theReminderComesOncePerDateAndOnlyWhileSomethingIsToPay() throws Exception {
        SignedUp a = business("taxalert");
        AlertSource source = alerts.stream().filter(s -> s.code().equals("ADVANCE_TAX_DUE")).findFirst().orElseThrow();
        LocalDate near = LocalDate.of(year + 1, 3, 5);
        assertThat(scan(a, source, near)).isEmpty();
        save(a, "PRESUMPTIVE", "20000", "", null).andExpect(status().isOk());
        assertThat(scan(a, source, near.minusDays(30))).isEmpty();
        var found = scan(a, source, near);
        assertThat(found).hasSize(1);
        assertThat(found.getFirst().notice().title()).isEqualTo("Advance tax is due by 15 Mar " + (year + 1));
        assertThat(found.getFirst().notice().body()).contains("20000.00");
        assertThat(found.getFirst().recipients()).containsExactly(a.userId());
        assertThat(scan(a, source, near.plusDays(3)).getFirst().key()).isEqualTo(found.getFirst().key());
        pay(a, UUID.randomUUID(), today, "20000", "").andExpect(status().isOk());
        assertThat(scan(a, source, near)).isEmpty();
    }

    @Test
    void onlyThoseAllowedAndOnlyTheirOwnBusiness() throws Exception {
        SignedUp a = business("taxmine");
        SignedUp b = business("taxother");
        UUID id = UUID.randomUUID();
        save(a, "REGULAR", "40000", "", null).andExpect(status().isOk());
        pay(a, id, today, "100", "").andExpect(status().isOk());
        // The other business has the same PAN here and still sees nothing of the first.
        call(get(BASE), b).andExpect(status().isOk()).andExpect(jsonPath("$.estimate").doesNotExist()).andExpect(jsonPath("$.payments.length()").value(0));
        call(delete(BASE + "/payments/" + id), b).andExpect(status().isNotFound());
        pay(b, id, today, "100", "").andExpect(status().isConflict());
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE).header("Authorization", staff(a, "ACCOUNTANT"))).andExpect(status().isOk()).andExpect(jsonPath("$.canManage").value(true));
        mvc.perform(get(BASE).header("Authorization", staff(a, "BRANCH_MANAGER"))).andExpect(status().isForbidden());
        mvc.perform(delete(BASE + "/payments/" + id).header("Authorization", staff(a, "BILLING_OPERATOR"))).andExpect(status().isForbidden());
    }

    private List<AlertSource.Finding> scan(SignedUp who, AlertSource source, LocalDate day) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> source.scan(who.tenantId(), 15, day, Instant.now()));
    }

    private SignedUp business(String name) throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, name, "items-terms");
        UUID company = UUID.randomUUID();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', ?, '1 Test Street', '600001', 'Chennai', '33', now(), now())", company, a.tenantId(), PAN);
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())", UUID.randomUUID(), a.tenantId(), company);
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, ?, ?, ?, now(), now())", UUID.randomUUID(), a.tenantId(), company, Date.valueOf(LocalDate.of(year, 4, 1)), Date.valueOf(LocalDate.of(year + 1, 3, 31)), Date.valueOf(LocalDate.of(year, 4, 1)));
            return null;
        });
        return a;
    }

    private ResultActions save(SignedUp who, String scheme, String estimate, String deducted, String ifMatch) throws Exception {
        MockHttpServletRequestBuilder r = put(BASE + "/estimate").contentType(MediaType.APPLICATION_JSON).content("{\"pan\":\"%s\",\"taxYear\":%d,\"scheme\":\"%s\",\"estimatedTax\":\"%s\"%s}".formatted(PAN, year, scheme, estimate, deducted.isEmpty() ? "" : ",\"taxDeducted\":\"" + deducted + "\""));
        return call(ifMatch == null ? r : r.header("If-Match", ifMatch), who);
    }

    private ResultActions pay(SignedUp who, UUID id, LocalDate on, String amount, String challan) throws Exception {
        return call(post(BASE + "/payments").contentType(MediaType.APPLICATION_JSON).content("{\"id\":\"%s\",\"pan\":\"%s\",\"taxYear\":%d,\"paidOn\":\"%s\",\"amount\":\"%s\",\"challanNo\":\"%s\"}".formatted(id, PAN, year, on, amount, challan)), who);
    }

    private void entry(SignedUp who, String type, String account, String money, String amount) throws Exception {
        call(post("/api/v1/accounting/cash-entries").contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"%s\",\"type\":\"%s\",\"date\":\"%s\",\"accountId\":\"%s\",\"moneyId\":\"%s\",\"amount\":\"%s\",\"narration\":\"Test\"}".formatted(UUID.randomUUID(), type, today, account, money, amount)), who).andExpect(status().is2xxSuccessful());
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, java.util.Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    private String body(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return call(req, who).andReturn().getResponse().getContentAsString();
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
