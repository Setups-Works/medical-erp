package com.setupsworks.marunthagam.modules.compliance;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** ADM-09: one business's longer period never shows in another; nothing goes below the legal minimum. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = { "meno.security.jwt.allow-ephemeral-key=true", "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=rt-terms", "meno.rate-limit.enabled=false" })
@AutoConfigureMockMvc
class RetentionIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void periodsArePerTenantAndNeverBelowTheMinimum() throws Exception {
        SignedUp a = CrossTenantSupport.signUp(mvc, "rta", "rt-terms");
        SignedUp b = CrossTenantSupport.signUp(mvc, "rtb", "rt-terms");
        String url = "/api/v1/compliance/retention";
        mvc.perform(put(url + "/policies/GST_RECORDS").header("Authorization", a.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"keepYears\":2,\"legalHold\":false}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(url + "/policies/GST_RECORDS").header("Authorization", a.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"keepYears\":10,\"legalHold\":true}"))
                .andExpect(status().isNoContent());
        String years = "$.policies[?(@.code=='GST_RECORDS')].keepYears";
        mvc.perform(get(url).header("Authorization", a.bearer())).andExpect(jsonPath(years).value(10));
        mvc.perform(get(url).header("Authorization", b.bearer())).andExpect(jsonPath(years).value(6));
    }
}
