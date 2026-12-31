package com.setupsworks.marunthagam.modules.crm;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/** PTY-08: the loyalty rules belong to one business (cross-tenant). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=crm-terms",
        "meno.rate-limit.enabled=false"
})
@AutoConfigureMockMvc
class LoyaltyProgramIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void rulesBelongToOneBusiness() throws Exception {
        SignedUp a = signUp("crmpa");
        SignedUp b = signUp("crmpb");
        as(a, put("/api/v1/crm/loyalty-program").content("""
                {"enabled":true,"pointsPerHundred":1,"pointValue":0.5,"minRedeemPoints":10,"version":-1}"""))
                .andExpect(status().isOk());
        as(a, get("/api/v1/crm/loyalty-program")).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
        as(b, get("/api/v1/crm/loyalty-program")).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
    }

    private SignedUp signUp(String label) throws Exception {
        return CrossTenantSupport.signUp(mvc, label, "crm-terms");
    }

    private ResultActions as(SignedUp who, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", who.bearer()).contentType(MediaType.APPLICATION_JSON));
    }
}
