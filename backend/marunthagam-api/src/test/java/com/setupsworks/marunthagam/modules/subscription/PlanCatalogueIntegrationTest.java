package com.setupsworks.marunthagam.modules.subscription;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.junit.jupiter.Testcontainers;

/** /platform/plans (LIC-01) on PostgreSQL 17: staff keep plans, a business never sees them. Synthetic data only. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "meno.auth.refresh-cookie-secure=false",
        "meno.signup.terms-version=plan-terms",
        "meno.rate-limit.enabled=false",
        "meno.platform.bootstrap.email=Plans@Platform.test",
        "meno.platform.bootstrap.full-name=Test Admin",
        "meno.platform.bootstrap.password=platform-pass-123"
})
@AutoConfigureMockMvc
class PlanCatalogueIntegrationTest {

    private static final String BASE = "/api/v1/platform/plans";
    private static final String PLAN = """
            {"code":"RETAIL_STD_1Y","name":"Retail Standard","edition":"RETAIL","maxUsers":5,"maxBranches":1,
             "features":["OFFLINE_BILLING"],"durationMonths":12,"graceDays":15,"listPrice":"11999",
             "active":true,"validFrom":"2027-04-01"}""";

    @Autowired
    MockMvc mvc;

    @Test
    void staffKeepPlansAndBusinessesCannotSeeThem() throws Exception {
        String staff = "Bearer " + JsonPath.read(send(MockMvcRequestBuilders.post("/api/v1/platform/auth/login"), null,
                "{\"email\":\"plans@platform.test\",\"password\":\"platform-pass-123\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.accessToken");

        String made = send(MockMvcRequestBuilders.post(BASE), staff, PLAN).andExpect(status().isCreated())
                .andExpect(jsonPath("$.listPrice").value("11999.00")).andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.features[0]").value("OFFLINE_BILLING"))
                .andExpect(jsonPath("$.maxDevices").doesNotExist()).andReturn().getResponse().getContentAsString();
        String url = BASE + "/" + JsonPath.<String>read(made, "$.id");
        send(MockMvcRequestBuilders.post(BASE), staff, PLAN).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_PLAN_EXISTS"));
        for (String bad : new String[] { PLAN.replace("RETAIL_STD_1Y", "bad code"),
                PLAN.replace("\"maxUsers\":5", "\"maxUsers\":0"), PLAN.replace("11999", "-1"),
                PLAN.replace("OFFLINE_BILLING", "offline billing"),
                PLAN.replace("\"validFrom\":\"2027-04-01\"", "\"validFrom\":\"2027-04-01\",\"validTo\":\"2027-03-01\""),
                PLAN.replace("\"durationMonths\":12", "\"durationMonths\":0") }) {
            send(MockMvcRequestBuilders.post(BASE), staff, bad).andExpect(status().isBadRequest());
        }
        String off = PLAN.replace("\"active\":true", "\"active\":false");
        send(MockMvcRequestBuilders.put(url).header("If-Match", "\"0\""), staff, off).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.version").value(1));
        send(MockMvcRequestBuilders.put(url).header("If-Match", "\"0\""), staff, PLAN)
                .andExpect(status().isConflict());
        send(MockMvcRequestBuilders.get(BASE), staff, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].code").value("RETAIL_STD_1Y"));

        // A business's token never works in the staff realm, whoever the business is.
        SignedUp a = CrossTenantSupport.signUp(mvc, "plana", "plan-terms");
        send(MockMvcRequestBuilders.get(BASE), a.bearer(), null).andExpect(status().is4xxClientError());
        send(MockMvcRequestBuilders.post(BASE), a.bearer(), PLAN).andExpect(status().is4xxClientError());
        send(MockMvcRequestBuilders.get(BASE), null, null).andExpect(status().isUnauthorized());
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String authorization, String json)
            throws Exception {
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }
}
