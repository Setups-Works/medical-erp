package com.setupsworks.marunthagam.modules.accounting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;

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
import org.testcontainers.junit.jupiter.Testcontainers;

/** RPT-21: an agent's voucher posts once, and another business never sees it. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=cv-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class CommissionVoucherIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void postsOnceAndStaysPrivate() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "cva", "cv-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "cvb", "cv-terms");
        String url = "/api/v1/accounting/commission-vouchers";
        LocalDate day = LocalDate.now().minusDays(2);
        String body = "{\"id\":\"" + UUID.randomUUID() + "\",\"payeeType\":\"AGENT\",\"agentName\":\"Asha\","
                + "\"from\":\"" + day + "\",\"to\":\"" + day + "\",\"baseAmount\":1000,\"percent\":5}";
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(url).header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.commission").value("50.00"));
        }
        // The purchase side of the same period is its own voucher; it cannot be posted twice either.
        String bought = body.replaceFirst("\"id\":\"[^\"]+\"", "\"id\":\"" + UUID.randomUUID() + "\"")
                .replace("\"percent\":5", "\"percent\":2,\"side\":\"PURCHASE\"");
        mvc.perform(post(url).header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(bought)).andExpect(status().isOk()).andExpect(jsonPath("$.commission").value("20.00"))
                .andExpect(jsonPath("$.side").value("PURCHASE"));
        String again = bought.replaceFirst("\"id\":\"[^\"]+\"", "\"id\":\"" + UUID.randomUUID() + "\"");
        mvc.perform(post(url).header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(again)).andExpect(status().isConflict());
        mvc.perform(post(url).header("Authorization", a.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(again.replace("\"AGENT\"", "\"SALESMAN\""))).andExpect(status().isBadRequest());
        mvc.perform(get(url).header("Authorization", a.bearer())).andExpect(jsonPath("$.items.length()").value(2));
        mvc.perform(get(url).header("Authorization", b.bearer())).andExpect(jsonPath("$.items").isEmpty());
    }
}
