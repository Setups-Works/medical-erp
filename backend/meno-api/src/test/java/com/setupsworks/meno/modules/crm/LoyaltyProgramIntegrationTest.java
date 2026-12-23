package com.setupsworks.meno.modules.crm;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.setupsworks.meno.support.AbstractAuthIntegrationTest;

/** PTY-08 rules belong to one business (cross-tenant). */
class LoyaltyProgramIntegrationTest extends AbstractAuthIntegrationTest {

    @Test
    void rulesBelongToOneBusiness() throws Exception {
        String a = bearer("PTY-08 Medicals A");
        String b = bearer("PTY-08 Medicals B");
        mvc.perform(with(a, put("/api/v1/crm/loyalty-program")).contentType(MediaType.APPLICATION_JSON).content("""
                {"enabled":true,"pointsPerHundred":1,"pointValue":0.5,"minRedeemPoints":10,"version":-1}"""))
                .andExpect(status().isOk());
        mvc.perform(with(b, get("/api/v1/crm/loyalty-program"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
    }

    private MockHttpServletRequestBuilder with(String token, MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + token);
    }

    private String bearer(String business) throws Exception {
        var owner = register("crm." + UUID.randomUUID() + "@example.com", PASSWORD, business);
        return body(login(owner.email(), PASSWORD).andReturn()).get("accessToken").asString();
    }
}
