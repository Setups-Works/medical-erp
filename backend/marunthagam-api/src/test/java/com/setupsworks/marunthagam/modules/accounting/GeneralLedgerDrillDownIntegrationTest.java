package com.setupsworks.marunthagam.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** The drill-down of the general ledger (ACX-13): a ledger names its system code, an entry names its voucher, and the voucher shows every line and its source. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false", "meno.signup.terms-version=items-terms" })
@AutoConfigureMockMvc
class GeneralLedgerDrillDownIntegrationTest {

    private static final String BOOKS = "/api/v1/accounting";

    @Autowired
    MockMvc mvc;

    @Test
    void aBalanceLeadsToItsEntriesTheirVoucherAndTheDocumentThatMadeIt() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "gldrill", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "gldrillb", "items-terms");
        String list = call(get(BOOKS + "/cash-entries?type=EXPENSE"), a).andReturn().getResponse().getContentAsString();
        String account = JsonPath.read(list, "$.accounts[0].id");
        String cash = JsonPath.<List<String>>read(list, "$.moneyLedgers[?(@.name == 'Cash')].id").getFirst();
        UUID id = UUID.randomUUID();
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        mvc.perform(post(BOOKS + "/cash-entries").header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"%s\",\"type\":\"EXPENSE\",\"date\":\"%s\",\"accountId\":\"%s\",\"moneyId\":\"%s\",\"amount\":\"250.00\",\"narration\":\"Courier\"}".formatted(id, today, account, cash))).andExpect(status().isOk());

        // The chart tells which ledger is the cash one (a system code), so a dashboard tile can open it.
        String ledgers = call(get(BOOKS + "/ledgers"), a).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(ledgers, "$.items[?(@.id == '" + cash + "')].systemCode")).containsExactly("CASH");
        // The cash ledger's entry names its voucher; the voucher shows both lines and what made it.
        String book = call(get(BOOKS + "/ledgers/" + cash + "/entries"), a).andExpect(status().isOk()).andExpect(jsonPath("$.entries.length()").value(1)).andReturn().getResponse().getContentAsString();
        String voucher = JsonPath.read(book, "$.entries[0].voucherId");
        call(get(BOOKS + "/vouchers/" + voucher), a).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(voucher)).andExpect(jsonPath("$.narration").value("Courier")).andExpect(jsonPath("$.total").value("250.00"))
                .andExpect(jsonPath("$.lines.length()").value(2)).andExpect(jsonPath("$.sourceType").exists()).andExpect(jsonPath("$.sourceId").exists());
        String v = call(get(BOOKS + "/vouchers/" + voucher), a).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(v, "$.lines[?(@.debit != null)].debit")).containsExactly("250.00");
        assertThat(JsonPath.<List<String>>read(v, "$.lines[?(@.credit != null)].credit")).containsExactly("250.00");
        assertThat(JsonPath.<List<String>>read(v, "$.lines[?(@.credit != null)].ledgerId")).containsExactly(cash);
        // Another business can't open it, and an unknown id is a 404 with a code.
        call(get(BOOKS + "/vouchers/" + voucher), b).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ACCOUNTING_VOUCHER_NOT_FOUND"));
        call(get(BOOKS + "/vouchers/" + UUID.randomUUID()), a).andExpect(status().isNotFound());
        call(get(BOOKS + "/vouchers/not-a-uuid"), a).andExpect(status().isBadRequest());
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
