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

/** Final accounts (ACX-07): the trading account, profit and loss account, balance sheet and group register from the ledgers and the stock, with range rules, permissions and cross-tenant. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class FinalAccountsIntegrationTest {

    private static final String BASE = "/api/v1/accounting/final-accounts";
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
    void theStatementsComeFromTheLedgersAndTheStockAndTheBalanceSheetBalances() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "finacc", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "finaccb", "items-terms");
        LocalDate today = LocalDate.now(IST);
        LocalDate start = today.minusDays(60);
        UUID company = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("insert into company (id, tenant_id, registration_type, legal_name, pan, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, 'UNREGISTERED', 'Test Medicals', 'ABCDE1234F', '1 Test Street', '600001', 'Chennai', '33', now(), now())", company, a.tenantId());
            jdbc.update("insert into branch (id, tenant_id, company_id, name, code, is_head_office, address_line1, pin, city, state_code, created_at, updated_at) values (?, ?, ?, 'Main shop', 'MAIN', true, '1 Test Street', '600001', 'Chennai', '33', now(), now())", branch, a.tenantId(), company);
            jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, updated_at) values (?, ?, ?, ?, ?, ?, now(), now())", UUID.randomUUID(), a.tenantId(), company, Date.valueOf(start.minusDays(30)), Date.valueOf(today.plusDays(300)), Date.valueOf(start.minusDays(30)));
            return null;
        });
        String list = call(get(BOOKS + "?type=EXPENSE"), a).andReturn().getResponse().getContentAsString();
        String income = call(get(BOOKS + "?type=INCOME"), a).andReturn().getResponse().getContentAsString();
        String rent = JsonPath.read(list, "$.accounts[0].id");
        String earned = JsonPath.read(income, "$.accounts[0].id");
        String cash = JsonPath.<List<String>>read(list, "$.moneyLedgers[?(@.name == 'Cash')].id").getFirst();
        entry(a, "INCOME", earned, cash, "1000.00", start.plusDays(10).toString()).andExpect(status().is2xxSuccessful());
        entry(a, "EXPENSE", rent, cash, "300.00", start.plusDays(20).toString()).andExpect(status().is2xxSuccessful());
        // 5 packs bought before the books at 8 each: 40 of stock all along.
        UUID item = Uuids.v7();
        UUID batch = Uuids.v7();
        TenantContext.callAs(a.tenantId(), a.userId(), () -> {
            jdbc.update("insert into item (id, tenant_id, name, is_active, created_at, updated_at) values (?, ?, 'Sample', true, now(), now())", item, a.tenantId());
            jdbc.update("insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, landed_cost, status, created_at, updated_at) values (?, ?, ?, ?, 'B1', current_date + 400, 20, 8, 'ACTIVE', now(), now())", batch, a.tenantId(), branch, item);
            jdbc.update("insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, updated_at) values (?, ?, ?, 5, now(), now())", batch, a.tenantId(), branch);
            jdbc.update("insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type, occurred_at, created_at) values (?, ?, ?, ?, 5, 'OPENING', ?::timestamptz, now())", Uuids.v7(), a.tenantId(), branch, batch, start.minusDays(5) + "T10:00:00+05:30");
            return null;
        });

        String body = call(get(BASE + "?from=" + start + "&to=" + today), a).andExpect(status().isOk()).andExpect(jsonPath("$.openingStock").value("40.00")).andExpect(jsonPath("$.closingStock").value("40.00")).andExpect(jsonPath("$.netProfit").value("700.00"))
                .andExpect(jsonPath("$.balanced").value(true)).andExpect(jsonPath("$.assets.total").value("740.00")).andExpect(jsonPath("$.liabilities.total").value("740.00")).andExpect(jsonPath("$.tradingDebit.lines[0].label").value("Opening stock"))
                .andExpect(jsonPath("$.tradingCredit.lines[?(@.label == 'Closing stock')].amount").value("40.00")).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(body, "$.assets.lines[?(@.label == 'Stock in hand')].amount")).containsExactly("40.00");
        assertThat(JsonPath.<List<String>>read(body, "$.liabilities.lines[?(@.label == 'Stock brought in before the books')].amount")).containsExactly("40.00");
        assertThat(JsonPath.<List<String>>read(body, "$.groups[*].name")).isNotEmpty();
        // A period before the books: no profit, no stock yet.
        call(get(BASE + "?from=" + start.minusDays(20) + "&to=" + start.minusDays(10)), a).andExpect(jsonPath("$.netProfit").value("0.00")).andExpect(jsonPath("$.closingStock").value("0.00")).andExpect(jsonPath("$.openingStock").value("0.00"));
        // A period around the stock coming in: opening nothing, closing 40, gross profit shows the stock.
        call(get(BASE + "?from=" + start.minusDays(8) + "&to=" + start.minusDays(2)), a).andExpect(jsonPath("$.openingStock").value("0.00")).andExpect(jsonPath("$.closingStock").value("40.00")).andExpect(jsonPath("$.grossProfit").value("40.00"));
        // The default period follows the financial year; the range rules.
        call(get(BASE), a).andExpect(status().isOk()).andExpect(jsonPath("$.to").value(today.toString())).andExpect(jsonPath("$.from").value(start.minusDays(30).toString()));
        call(get(BASE + "?from=" + today + "&to=" + start), a).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FINAL_ACCOUNTS_RANGE_INVALID"));
        call(get(BASE + "?from=2000-01-01&to=" + today), a).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FINAL_ACCOUNTS_RANGE_TOO_LARGE"));
        // Permissions, sign-in and another business.
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE).header("Authorization", staff(a, "ACCOUNTANT"))).andExpect(status().isOk());
        mvc.perform(get(BASE).header("Authorization", staff(a, "BILLING_OPERATOR"))).andExpect(status().isForbidden());
        call(get(BASE + "?from=" + start + "&to=" + today), b).andExpect(status().isOk()).andExpect(jsonPath("$.closingStock").value("0.00")).andExpect(jsonPath("$.netProfit").value("0.00")).andExpect(jsonPath("$.balanced").value(true));
    }

    private ResultActions entry(SignedUp who, String type, String account, String money, String amount, String date) throws Exception {
        return mvc.perform(post(BOOKS).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"%s\",\"type\":\"%s\",\"date\":\"%s\",\"accountId\":\"%s\",\"moneyId\":\"%s\",\"amount\":\"%s\",\"narration\":\"Test\"}".formatted(UUID.randomUUID(), type, date, account, money, amount)));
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
    private long count(SignedUp who, String sql) {
        return TenantContext.callAs(who.tenantId(), who.userId(), () -> jdbc.queryForObject(sql, Long.class));
    }
}
