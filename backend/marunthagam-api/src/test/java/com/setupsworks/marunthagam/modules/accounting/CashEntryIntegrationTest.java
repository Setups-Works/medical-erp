package com.setupsworks.marunthagam.modules.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.context.annotation.Import;
import com.setupsworks.marunthagam.support.TestcontainersConfiguration;
import com.setupsworks.marunthagam.support.CrossTenantSupport;
import com.setupsworks.marunthagam.support.CrossTenantSupport.SignedUp;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=items-terms"
})
@AutoConfigureMockMvc
class CashEntryIntegrationTest {

    private static final String BASE = "/api/v1/accounting/cash-entries";

    @Autowired
    MockMvc mvc;

    @Test
    void anExpenseIsPostedOnceReversedAndKeptInsideItsBusiness() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "cashe", "items-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "cashf", "items-terms");
        String list = call(get(BASE + "?type=EXPENSE"), a).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        String account = JsonPath.read(list, "$.accounts[0].id");
        String cash = JsonPath.<java.util.List<String>>read(list, "$.moneyLedgers[?(@.name == 'Cash')].id").getFirst();
        UUID id = UUID.randomUUID();

        send(a, body(id, "EXPENSE", account, cash, "0")).andExpect(status().isBadRequest());
        send(a, body(id, "EXPENSE", cash, cash, "10")).andExpect(status().isBadRequest());
        send(a, body(id, "EXPENSE", account, account, "10")).andExpect(status().isBadRequest());
        send(a, body(id, "EXPENSE", account, cash, "1500.50")).andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value("1500.50"));
        send(a, body(id, "EXPENSE", account, cash, "1500.50")).andExpect(status().isOk());
        send(a, body(id, "EXPENSE", account, cash, "99")).andExpect(status().isConflict());
        call(get(BASE + "?type=EXPENSE"), a).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.total").value("1500.50"));

        call(get(BASE + "?type=EXPENSE"), b).andExpect(jsonPath("$.items.length()").value(0));
        call(post(BASE + "/" + id + "/reverse?type=EXPENSE"), b).andExpect(status().isNotFound());
        send(b, body(UUID.randomUUID(), "EXPENSE", account, cash, "10")).andExpect(status().isBadRequest());

        call(post(BASE + "/" + id + "/reverse?type=EXPENSE"), a).andExpect(jsonPath("$.reversed").value(true));
        call(post(BASE + "/" + id + "/reverse?type=EXPENSE"), a).andExpect(status().isOk());
        call(get(BASE + "?type=EXPENSE"), a).andExpect(jsonPath("$.total").value("0.00"));

        String income = call(get(BASE + "?type=INCOME"), a).andReturn().getResponse().getContentAsString();
        String earned = JsonPath.read(income, "$.accounts[0].id");
        send(a, body(UUID.randomUUID(), "INCOME", earned, cash, "200")).andExpect(status().isOk());
        String books = call(get("/api/v1/accounting/trial-balance"), a).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Boolean>read(books, "$.balanced")).isTrue();
    }

    private static String body(UUID id, String type, String account, String money, String amount) {
        return """
                {"id":"%s","type":"%s","date":"%s","accountId":"%s","moneyId":"%s","amount":"%s","narration":"Rent"}"""
                .formatted(id, type, java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")), account, money, amount);
    }

    private ResultActions send(SignedUp who, String json) throws Exception {
        return mvc.perform(post(BASE).header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions call(MockHttpServletRequestBuilder req, SignedUp who) throws Exception {
        return mvc.perform(req.header("Authorization", who.bearer()));
    }
}
