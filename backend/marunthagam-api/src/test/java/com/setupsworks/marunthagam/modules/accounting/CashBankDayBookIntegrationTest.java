package com.setupsworks.marunthagam.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The cash book, bank book and day book (ACC-06): receipts and payments with a running balance, a period, the voucher types, cross-tenant. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class CashBankDayBookIntegrationTest {

    private static final String BOOKS = "/api/v1/accounting";

    @Autowired
    MockMvc mvc;

    @Test
    void cashAndBankBooksShowReceiptsAndPaymentsAndTheDayBookEveryVoucher() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "cashbook", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "cashbookb", "items-terms");
        String expense = call(get(BOOKS + "/cash-entries?type=EXPENSE"), a).andReturn().getResponse().getContentAsString();
        String income = call(get(BOOKS + "/cash-entries?type=INCOME"), a).andReturn().getResponse().getContentAsString();
        String rent = JsonPath.read(expense, "$.accounts[0].id");
        String earned = JsonPath.read(income, "$.accounts[0].id");
        String cash = JsonPath.<List<String>>read(expense, "$.moneyLedgers[?(@.name == 'Cash')].id").getFirst();
        String today = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
        entry(a, "EXPENSE", rent, cash, "300.00", today);
        entry(a, "INCOME", earned, cash, "1000.00", today);

        // Cash book: 1000 in, 300 out, closing 700 Dr; the counter ledger is named; the opening is empty.
        call(get(BOOKS + "/cash-book"), a).andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("CASH")).andExpect(jsonPath("$.opening.amount").value("0.00")).andExpect(jsonPath("$.entries.length()").value(2))
                .andExpect(jsonPath("$.totalReceipts").value("1000.00")).andExpect(jsonPath("$.totalPayments").value("300.00")).andExpect(jsonPath("$.closing.amount").value("700.00")).andExpect(jsonPath("$.closing.side").value("DR"))
                .andExpect(jsonPath("$.truncated").value(false)).andExpect(jsonPath("$.entries[0].counterCount").value(1)).andExpect(jsonPath("$.ledgers").isNotEmpty());
        String book = call(get(BOOKS + "/cash-book"), a).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(book, "$.entries[*].running.amount")).hasSize(2);
        // A period before the entries shows nothing; the day after shows the entries as the opening.
        call(get(BOOKS + "/cash-book?from=2020-01-01&to=2020-01-31"), a).andExpect(jsonPath("$.entries.length()").value(0)).andExpect(jsonPath("$.closing.amount").value("0.00"));
        call(get(BOOKS + "/cash-book?from=" + LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1) + "&to=" + LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2)), a).andExpect(jsonPath("$.opening.amount").value("700.00"))
                .andExpect(jsonPath("$.entries.length()").value(0));
        call(get(BOOKS + "/cash-book?from=2026-12-31&to=2026-01-01"), a).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_RANGE_INVALID"));
        call(get(BOOKS + "/cash-book?from=2000-01-01&to=2026-01-01"), a).andExpect(status().isBadRequest());
        // The bank book has no entries yet.
        call(get(BOOKS + "/bank-book"), a).andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("BANK")).andExpect(jsonPath("$.entries.length()").value(0)).andExpect(jsonPath("$.closing.amount").value("0.00"));

        // Day book: both vouchers, filter by type, the types the business has, totals; bad type refused.
        String day = call(get(BOOKS + "/day-book"), a).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.totalAmount").value("1300.00")).andReturn().getResponse().getContentAsString();
        String type = JsonPath.read(day, "$.items[0].voucherType");
        assertThat(JsonPath.<List<String>>read(day, "$.types")).contains(type);
        call(get(BOOKS + "/day-book?type=" + type), a).andExpect(jsonPath("$.totalItems").value(1));
        call(get(BOOKS + "/day-book?type=bad%20type"), a).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_VOUCHER_TYPE_INVALID"));
        call(get(BOOKS + "/day-book?size=1&page=1"), a).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.totalPages").value(2));
        call(get(BOOKS + "/day-book?page=9"), a).andExpect(jsonPath("$.items.length()").value(0));

        // Another business sees nothing of it.
        call(get(BOOKS + "/cash-book"), b).andExpect(jsonPath("$.entries.length()").value(0)).andExpect(jsonPath("$.closing.amount").value("0.00"));
        call(get(BOOKS + "/day-book"), b).andExpect(jsonPath("$.totalItems").value(0));
    }

    private void entry(SignedUp who, String type, String account, String money, String amount, String date) throws Exception {
        mvc.perform(post(BOOKS + "/cash-entries").header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"%s\",\"type\":\"%s\",\"date\":\"%s\",\"accountId\":\"%s\",\"moneyId\":\"%s\",\"amount\":\"%s\",\"narration\":\"Test\"}".formatted(UUID.randomUUID(), type, date, account, money, amount))).andExpect(status().isOk());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
