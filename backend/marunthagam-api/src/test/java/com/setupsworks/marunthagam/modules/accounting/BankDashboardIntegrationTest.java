package com.setupsworks.marunthagam.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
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

/** The bank dashboard (ACX-08): book and cleared balances, unreconciled entries, marking and unmarking, cheque totals, permissions, cross-tenant. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class BankDashboardIntegrationTest {

    private static final String BOOKS = "/api/v1/accounting";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AppUserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;

    @Test
    void balancesUnreconciledEntriesAndClearedMarks() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "bankdash", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "bankdashb", "items-terms");
        body(get(BOOKS + "/chart"), a); // opening the chart creates the default ledgers, the bank account among them
        String options = body(get(BOOKS + "/journal/options"), a);
        String bank = JsonPath.<List<String>>read(options, "$.ledgers[?(@.money == true && @.name != 'Cash')].id").getFirst();
        String bankName = JsonPath.<List<String>>read(options, "$.ledgers[?(@.id == '" + bank + "')].name").getFirst();
        entry(a, "INCOME", bank, "1000.00", TODAY.minusDays(1));
        entry(a, "EXPENSE", bank, "300.00", TODAY);

        String at = "$.accounts[?(@.ledgerId == '" + bank + "')]";
        String d = body(get(BOOKS + "/bank-dashboard"), a);
        assertThat(JsonPath.<List<String>>read(d, at + ".bookBalance.amount")).containsExactly("700.00");
        assertThat(JsonPath.<List<String>>read(d, at + ".clearedBalance.amount")).containsExactly("0.00");
        assertThat(JsonPath.<List<Integer>>read(d, at + ".unreconciledCount")).containsExactly(2);
        assertThat(JsonPath.<List<String>>read(d, at + ".unreconciledReceipts")).containsExactly("1000.00");
        assertThat(JsonPath.<List<String>>read(d, at + ".unreconciledPayments")).containsExactly("300.00");
        assertThat(JsonPath.<List<String>>read(d, at + ".oldestUnreconciled")).containsExactly(TODAY.minusDays(1).toString());
        assertThat(JsonPath.<Integer>read(d, "$.cheques.issued")).isZero();
        assertThat(JsonPath.<String>read(d, "$.cheques.receivedAmount")).isEqualTo("0.00");

        // Oldest first; only bank ledgers.
        String list = body(get(BOOKS + "/bank-entries"), a);
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].ledgerName")).containsExactly(bankName, bankName);
        String receipt = JsonPath.read(list, "$.items[0].id");
        String payment = JsonPath.read(list, "$.items[1].id");
        assertThat(JsonPath.<String>read(list, "$.items[0].receipt")).isEqualTo("1000.00");

        // The rules of the mark.
        clear(a.bearer(), TODAY.plusDays(1), receipt).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_CLEARED_ON_FUTURE"));
        clear(a.bearer(), TODAY.minusDays(1), receipt, payment).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_CLEARED_ON_BEFORE_ENTRY"));
        clear(a.bearer(), TODAY, receipt, UUID.randomUUID().toString()).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ACCOUNTING_BANK_ENTRY_NOT_FOUND"));
        clear(a.bearer(), TODAY).andExpect(status().isBadRequest());
        // An entry on a ledger that is not a bank one can't be marked.
        String other = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject("select id::text from voucher_entry where tenant_id = ? and ledger_id <> ?::uuid limit 1", String.class, a.tenantId(), bank));
        clear(a.bearer(), TODAY, other).andExpect(status().isNotFound());
        // Nothing was marked by the refused calls.
        call(get(BOOKS + "/bank-entries?cleared=true"), a).andExpect(jsonPath("$.totalItems").value(0));

        clear(a.bearer(), TODAY, receipt).andExpect(status().isOk()).andExpect(jsonPath("$[0].clearedOn").value(TODAY.toString()));
        clear(a.bearer(), TODAY, receipt, payment).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNTING_ENTRY_ALREADY_CLEARED"));
        d = body(get(BOOKS + "/bank-dashboard"), a);
        assertThat(JsonPath.<List<String>>read(d, at + ".bookBalance.amount")).containsExactly("700.00");
        assertThat(JsonPath.<List<String>>read(d, at + ".clearedBalance.amount")).containsExactly("1000.00");
        assertThat(JsonPath.<List<Integer>>read(d, at + ".unreconciledCount")).containsExactly(1);
        call(get(BOOKS + "/bank-entries?cleared=true&ledgerId=" + bank), a).andExpect(jsonPath("$.totalItems").value(1)).andExpect(jsonPath("$.items[0].id").value(receipt));

        // Another business sees and changes nothing of it.
        call(get(BOOKS + "/bank-entries"), b).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        assertThat(JsonPath.<Integer>read(body(get(BOOKS + "/bank-dashboard"), b), "$.unreconciledCount")).isZero();
        clear(b.bearer(), TODAY, payment).andExpect(status().isNotFound());
        unclear(b.bearer(), receipt).andExpect(status().isNotFound());

        // An accountant may mark; a billing operator may not even look.
        String accountant = staff(a, "ACCOUNTANT");
        clear(accountant, TODAY, payment).andExpect(status().isOk());
        String operator = staff(a, "BILLING_OPERATOR");
        mvc.perform(get(BOOKS + "/bank-dashboard").header("Authorization", operator)).andExpect(status().isForbidden());
        clear(operator, TODAY, payment).andExpect(status().isForbidden());

        // Taking the mark back is audited and can be done once.
        unclear(a.bearer(), receipt).andExpect(status().isOk()).andExpect(jsonPath("$[0].clearedOn").doesNotExist());
        unclear(a.bearer(), receipt).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNTING_ENTRY_NOT_CLEARED"));
        Long audited = TenantContext.callAs(a.tenantId(), a.userId(), () -> jdbc.queryForObject("select count(*) from audit_log where tenant_id = ? and entity_type = 'LEDGER' and entity_id::text = ?", Long.class, a.tenantId(), bank));
        assertThat(audited).isEqualTo(3);
    }

    private ResultActions clear(String bearer, LocalDate on, String... ids) throws Exception {
        return mvc.perform(post(BOOKS + "/bank-entries/clear").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{\"entryIds\":%s,\"clearedOn\":\"%s\"}".formatted(json(ids), on)));
    }

    private ResultActions unclear(String bearer, String... ids) throws Exception {
        return mvc.perform(post(BOOKS + "/bank-entries/unclear").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{\"entryIds\":%s}".formatted(json(ids))));
    }

    private static String json(String... ids) {
        return ids.length == 0 ? "[]" : "[\"" + String.join("\",\"", ids) + "\"]";
    }

    private void entry(SignedUp who, String type, String money, String amount, LocalDate date) throws Exception {
        String account = JsonPath.read(body(get(BOOKS + "/cash-entries?type=" + type), who), "$.accounts[0].id");
        mvc.perform(post(BOOKS + "/cash-entries").header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"%s\",\"type\":\"%s\",\"date\":\"%s\",\"accountId\":\"%s\",\"moneyId\":\"%s\",\"amount\":\"%s\",\"narration\":\"Test\"}".formatted(UUID.randomUUID(), type, date, account, money, amount))).andExpect(status().isOk());
    }

    private String staff(SignedUp owner, String role) throws Exception {
        String email = UUID.randomUUID() + "@staff.test";
        TenantContext.callAs(owner.tenantId(), owner.userId(), () -> users.save(new AppUser(owner.tenantId(), email, passwordEncoder.encode("staff-pass-12345"), "Staff " + role, Set.of(role), Instant.now())));
        String res = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"identifier\":\"%s\",\"password\":\"staff-pass-12345\"}".formatted(email))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(res, "$.accessToken");
    }

    private String body(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return call(req, who).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
