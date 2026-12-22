package com.setupsworks.meno.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import com.setupsworks.meno.support.CrossTenantSupport;
import com.setupsworks.meno.support.CrossTenantSupport.SignedUp;
import com.setupsworks.meno.support.TestcontainersConfiguration;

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

/** The cash book and bank book (ACC-06): receipts and payments of the money ledgers day by day, with openings and closings. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class CashBookIntegrationTest {

    private static final String BOOKS = "/api/v1/accounting";

    @Autowired
    MockMvc mvc;

    @Test
    void theCashBookShowsEachDaysReceiptsPaymentsAndClosingAndAnotherBusinessSeesNone() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "cashbk", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "cashbkb", "items-terms");
        String list = call(get(BOOKS + "/cash-entries?type=EXPENSE"), a).andReturn().getResponse().getContentAsString();
        String expense = JsonPath.read(list, "$.accounts[0].id");
        String cash = JsonPath.<List<String>>read(list, "$.moneyLedgers[?(@.name == 'Cash')].id").getFirst();
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        mvc.perform(post(BOOKS + "/cash-entries").header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"%s\",\"type\":\"EXPENSE\",\"date\":\"%s\",\"accountId\":\"%s\",\"moneyId\":\"%s\",\"amount\":\"250.00\",\"narration\":\"Courier\"}"
                        .formatted(UUID.randomUUID(), today, expense, cash))).andExpect(status().isOk());

        String body = call(get(BOOKS + "/cash-book?from=" + today + "&to=" + today), a).andExpect(status().isOk())
                .andExpect(jsonPath("$.book").value("CASH")).andExpect(jsonPath("$.days.length()").value(1))
                .andExpect(jsonPath("$.days[0].payments").value("250.00")).andExpect(jsonPath("$.days[0].receipts").value("0.00"))
                .andExpect(jsonPath("$.totalPayments").value("250.00")).andExpect(jsonPath("$.closing.side").value("CR"))
                .andExpect(jsonPath("$.days[0].entries[0].payment").value("250.00"))
                .andExpect(jsonPath("$.days[0].entries[0].narration").value("Courier"))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(body, "$.ledgers[*].id")).contains(cash);
        assertThat(JsonPath.<String>read(body, "$.days[0].entries[0].particulars")).isNotBlank();
        // A day with nothing posted has no row, and its opening carries the day before.
        call(get(BOOKS + "/cash-book?from=" + java.time.LocalDate.parse(today).plusDays(1) + "&to=" + java.time.LocalDate.parse(today).plusDays(1)), a)
                .andExpect(status().isOk()).andExpect(jsonPath("$.days.length()").value(0)).andExpect(jsonPath("$.opening.amount").value("250.00"));
        // One ledger of the book; the bank book is a different group; bad input is refused with a code.
        call(get(BOOKS + "/cash-book?ledgerId=" + cash), a).andExpect(status().isOk());
        call(get(BOOKS + "/cash-book?book=BANK&from=" + today + "&to=" + today), a).andExpect(status().isOk()).andExpect(jsonPath("$.days.length()").value(0));
        call(get(BOOKS + "/cash-book?ledgerId=" + UUID.randomUUID()), a).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ACCOUNTING_LEDGER_NOT_FOUND"));
        call(get(BOOKS + "/cash-book?book=OTHER"), a).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_BOOK_INVALID"));
        call(get(BOOKS + "/cash-book?from=2026-12-10&to=2026-12-01"), a).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ACCOUNTING_RANGE_INVALID"));
        // Cross-tenant: the other business sees its own empty book, and cannot ask for this business's ledger.
        call(get(BOOKS + "/cash-book?from=" + today + "&to=" + today), b).andExpect(status().isOk()).andExpect(jsonPath("$.days.length()").value(0));
        call(get(BOOKS + "/cash-book?ledgerId=" + cash), b).andExpect(status().isNotFound());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
